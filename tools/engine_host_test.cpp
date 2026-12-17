// Host-side verification harness for the Beatbox engine core.
// Build (from repo root):
//   clang++ -O2 -std=c++17 -I app/src/main/cpp tools/engine_host_test.cpp app/src/main/cpp/core/engine_core.cpp -o build/host/engine_host_test
// Run: build/host/engine_host_test

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstdio>
#include <cstdlib>
#include <cstring>
#include <string>
#include <vector>

#include "core/engine_core.h"

using namespace beatbox;

static int gFailures = 0;

#define CHECK(cond, msg)                                                  \
  do {                                                                    \
    if (!(cond)) {                                                        \
      std::printf("  FAIL: %s (%s:%d)\n", msg, __FILE__, __LINE__);       \
      gFailures++;                                                        \
    }                                                                     \
  } while (0)

static const int kSR = 48000;
static const int kLimiterDelay = kSR * 3 / 1000;

// Zero-mean square-wave pulse fixture: |x| is constant while the voice is
// active, so onset detection toggles only at true note starts and ends.
static int createPulseSound(EngineCore& core, float value, int frames, int chokeGroup = 0) {
  const int id = core.createSound();
  std::vector<float> pcm(frames, 0.0f);
  const int ramp = 24;
  for (int i = 0; i < frames; ++i) {
    float s = ((i / 64) % 2 == 0) ? value : -value;
    if (i < ramp) s *= static_cast<float>(i) / ramp;
    if (i > frames - 1 - ramp) s *= static_cast<float>(frames - 1 - i) / ramp;
    pcm[i] = s;
  }
  core.loadSound(id, pcm.data(), frames, kSR, chokeGroup);
  return id;
}

// Smooth tone fixture used for click tests (sample-to-sample steps stay small).
static int createToneSound(EngineCore& core, float value, int frames, int chokeGroup = 0) {
  const int id = core.createSound();
  std::vector<float> pcm(frames, 0.0f);
  const int ramp = 48;
  for (int i = 0; i < frames; ++i) {
    float s = value * static_cast<float>(std::sin(2.0 * 3.14159265358979 * 157.0 * i / kSR));
    if (i < ramp) s *= static_cast<float>(i) / ramp;
    if (i > frames - 1 - ramp) s *= static_cast<float>(frames - 1 - i) / ramp;
    pcm[i] = s;
  }
  core.loadSound(id, pcm.data(), frames, kSR, chokeGroup);
  return id;
}

static void setupSixRows(EngineCore& core) {
  for (int r = 0; r < kMaxRows; ++r) {
    int group = 0;
    if (r == 3 || r == 4) group = 1;
    if (r == 5) group = 2;
    int id = createPulseSound(core, 0.5f, 2000, group);
    core.setRowSound(r, id, group);
    core.setRowGain(r, 1.0f);
    core.setRowMute(r, false);
  }
}

static void commitSingleHit(EngineCore& core, int row, int step, float velocity, int semis, int nudge) {
  std::vector<float> vel(kMaxRows * kSteps, 0.0f);
  std::vector<int> sem(kMaxRows * kSteps, 0);
  std::vector<int> nud(kMaxRows * kSteps, 0);
  const int idx = row * kSteps + step;
  vel[idx] = velocity;
  sem[idx] = semis;
  nud[idx] = nudge;
  core.commitPattern(vel.data(), sem.data(), nud.data());
}

static std::vector<int> findOnsets(const std::vector<float>& stereo, float threshold = 2e-3f) {
  std::vector<int> onsets;
  const int frames = static_cast<int>(stereo.size() / 2);
  bool above = false;
  for (int f = 0; f < frames; ++f) {
    const float v = std::max(std::fabs(stereo[f * 2]), std::fabs(stereo[f * 2 + 1]));
    if (!above && v > threshold) {
      onsets.push_back(f);
      above = true;
    } else if (above && v <= threshold * 0.2f) {
      above = false;
    }
  }
  return onsets;
}

// Renders through renderBlock with a schedule of changing block sizes.
static std::vector<float> renderWithVariableBlocks(EngineCore& core, const std::vector<int>& blockSizes, int totalFrames) {
  std::vector<float> out;
  out.reserve(static_cast<size_t>(totalFrames) * 2);
  std::vector<float> block(1024 * 2);
  int rendered = 0;
  size_t bi = 0;
  while (rendered < totalFrames) {
    int n = blockSizes[bi % blockSizes.size()];
    bi++;
    if (rendered + n > totalFrames) n = totalFrames - rendered;
    core.renderBlock(block.data(), n);
    out.insert(out.end(), block.begin(), block.begin() + n * 2);
    rendered += n;
  }
  return out;
}

static double expectedFrame(double tick, double bpm, double sr) { return tick * (sr * 60.0 / (bpm * 96.0)); }

static void testOfflineOnsetAccuracy() {
  std::printf("[1] offline scheduling accuracy (96 PPQ, varied steps/nudges/tempos/swing)\n");
  const double bpms[] = {140.0, 90.0, 124.0, 137.0};
  int eventsChecked = 0;
  double maxDeviation = 0.0;

  for (double bpm : bpms) {
    for (double swing : {50.0, 58.0, 66.7}) {
      for (int step = 0; step < kSteps; ++step) {
        EngineCore core(kSR);
        setupSixRows(core);
        int nudge = (step % 3 == 0) ? 0 : ((step % 3 == 1) ? 5 : -4);
        commitSingleHit(core, 0, step, 1.0f, 0, nudge);
        std::vector<float> out;
        core.renderOffline(static_cast<float>(bpm), static_cast<float>(swing), 2, 0.05f, out);
        std::vector<int> onsets = findOnsets(out);
        const double swingTicks = (swing - 50.0) / 100.0 * 2.0 * kTicksPerStep;
        const double tick = step * kTicksPerStep + nudge + ((step & 1) ? swingTicks : 0.0);
        for (int loop = 0; loop < 2; ++loop) {
          const double expFrame = expectedFrame(loop * kLoopTicks + tick, bpm, kSR) + kLimiterDelay + 2;
          if (static_cast<size_t>(loop) >= onsets.size()) {
            CHECK(false, "missing onset");
            continue;
          }
          const double dev = onsets[loop] - expFrame;
          maxDeviation = std::max(maxDeviation, std::fabs(dev));
          // +2 accounts for the engine's 0.5 ms de-click ramp and the fixture's own ramp.
          CHECK(std::fabs(dev) <= 1.5, "onset farther than 1.5 frames from reference");
          eventsChecked++;
        }
      }
    }
  }
  std::printf("    events=%d max_deviation=%.2f frames (reference: absolute tick->frame math + 3 ms limiter look-ahead)\n",
              eventsChecked, maxDeviation);
  CHECK(maxDeviation <= 1.5, "offline onset accuracy");
  CHECK(eventsChecked == 4 * 3 * 16 * 2, "all events checked");
}

static void testRealtimeBlockSizes() {
  std::printf("[2] renderBlock scheduling with variable callback sizes\n");
  const std::vector<std::vector<int>> schedules = {
      {64}, {96}, {128}, {192}, {256}, {384}, {512}, {32, 48, 64, 96, 128, 240, 192, 384, 512, 77, 251},
  };
  int eventsChecked = 0;
  double maxDeviation = 0.0;
  for (const auto& sched : schedules) {
    EngineCore core(kSR);
    setupSixRows(core);
    // Four hits on the beat, one with swing-affected odd step, one on the wrap.
    std::vector<float> vel(kMaxRows * kSteps, 0.0f);
    vel[0 * kSteps + 0] = 1.0f;
    vel[1 * kSteps + 3] = 1.0f;
    vel[2 * kSteps + 8] = 1.0f;
    vel[3 * kSteps + 15] = 1.0f;
    std::vector<int> sem(kMaxRows * kSteps, 0), nud(kMaxRows * kSteps, 0);
    core.commitPattern(vel.data(), sem.data(), nud.data());
    core.setTempo(133.0f);
    core.setSwing(60.0f);
    core.requestPlay(true);
    const int loops = 3;
    const int total = static_cast<int>(std::floor(loops * kLoopTicks * (kSR * 60.0 / (133.0 * 96.0)))) - 512;
    std::vector<float> out = renderWithVariableBlocks(core, sched, total);
    std::vector<int> onsets = findOnsets(out);

    struct Ev { int step; int row; };
    const Ev evs[] = {{0, 0}, {3, 1}, {8, 2}, {15, 3}};
    std::vector<double> expected;
    const double swingTicks = (60.0 - 50.0) / 100.0 * 2.0 * kTicksPerStep;
    for (int loop = 0; loop < loops; ++loop) {
      for (const Ev& e : evs) {
        const double tick = loop * kLoopTicks + e.step * kTicksPerStep + ((e.step & 1) ? swingTicks : 0.0);
        expected.push_back(expectedFrame(tick, 133.0, kSR) + kLimiterDelay + 2);
      }
    }
    std::sort(expected.begin(), expected.end());
    if (static_cast<int>(onsets.size()) != static_cast<int>(expected.size())) {
      std::printf("    schedule first=%d: expected %zu onsets, found %zu\n", sched[0], expected.size(), onsets.size());
      CHECK(false, "onset count mismatch");
      continue;
    }
    double worst = 0.0;
    for (size_t i = 0; i < expected.size(); ++i) {
      const double dev = onsets[i] - expected[i];
      worst = std::max(worst, std::fabs(dev));
      CHECK(std::fabs(dev) <= 1.5, "realtime onset drift");
      eventsChecked++;
    }
    maxDeviation = std::max(maxDeviation, worst);
  }
  std::printf("    events=%d max_deviation=%.2f frames across %zu block schedules\n", eventsChecked, maxDeviation,
              schedules.size());
  CHECK(maxDeviation <= 1.5, "realtime onset accuracy");
}

static void testLimiterAndFiniteness() {
  std::printf("[3] limiter under a dense loud pattern\n");
  EngineCore core(kSR);
  setupSixRows(core);
  std::vector<float> vel(kMaxRows * kSteps, 1.5f);
  std::vector<int> sem(kMaxRows * kSteps, 0), nud(kMaxRows * kSteps, 0);
  core.commitPattern(vel.data(), sem.data(), nud.data());
  std::vector<float> out;
  core.renderOffline(160.0f, 50.0f, 4, 0.25f, out);
  double peak = 0.0, sumSq = 0.0;
  bool finite = true;
  for (float v : out) {
    if (!std::isfinite(v)) finite = false;
    peak = std::max(peak, static_cast<double>(std::fabs(v)));
    sumSq += static_cast<double>(v) * v;
  }
  const double rms = std::sqrt(sumSq / std::max<size_t>(1, out.size()));
  std::printf("    frames=%zu peak=%.4f rms=%.4f finite=%s\n", out.size() / 2, peak, rms, finite ? "yes" : "no");
  CHECK(finite, "offline output must be finite");
  CHECK(peak <= 0.901, "limiter ceiling");
  CHECK(rms > 0.05, "dense pattern must not be silent");
  CHECK(peak > 0.5, "dense pattern should be loud");
}

static void testSilentAndTail() {
  std::printf("[4] empty pattern is silent, tail decays\n");
  EngineCore core(kSR);
  setupSixRows(core);
  std::vector<float> out;
  core.renderOffline(140.0f, 50.0f, 1, 0.1f, out);
  double peak = 0.0;
  for (float v : out) peak = std::max(peak, static_cast<double>(std::fabs(v)));
  CHECK(peak == 0.0, "empty pattern must render silence");
  std::printf("    empty pattern peak=%.6f frames=%zu\n", peak, out.size() / 2);
}

static void testClickFreeRetrigger() {
  std::printf("[5] live retrigger, choke and transport stop are click-free\n");

  // --- 5a: rapid live retriggers of one voice ---
  {
    EngineCore core(kSR);
    const int tone = createToneSound(core, 0.7f, kSR / 4, 0);
    core.setRowSound(0, tone, 0);
    core.setRowGain(0, 1.0f);
    const int blocks = 200;
    const int blockSize = 30;
    float maxDiff = 0.0f;
    float prev = 0.0f;
    for (int b = 0; b < blocks; ++b) {
      if (b == 5 || b == 9 || b == 14 || b == 20) core.enqueueLiveRow(0, 1.0f, 0);
      std::vector<float> block(blockSize * 2);
      core.renderBlock(block.data(), blockSize);
      for (int i = 0; i < blockSize; ++i) {
        const float v = block[i * 2];
        maxDiff = std::max(maxDiff, std::fabs(v - prev));
        prev = v;
      }
    }
    std::printf("    retrigger max sample-to-sample step=%.4f\n", maxDiff);
    CHECK(maxDiff < 0.05f, "retrigger introduces a click");
  }

  // --- 5b: closed hat chokes a ringing open hat in the same group ---
  {
    EngineCore core(kSR);
    const int openTone = createToneSound(core, 0.5f, kSR / 2, 1);
    const int tinyTone = createToneSound(core, 0.0005f, kSR / 2, 1);
    core.setRowSound(1, openTone, 1);
    core.setRowGain(1, 1.0f);
    core.setRowSound(2, tinyTone, 1);
    core.setRowGain(2, 1.0f);

    core.enqueueLiveRow(1, 1.0f, 0);
    std::vector<float> b1(512 * 2);
    core.renderBlock(b1.data(), 512);
    float levelBefore = 0.0f;
    for (int i = 0; i < 512; ++i) levelBefore = std::max(levelBefore, std::fabs(b1[i * 2]));
    float p = b1[511 * 2];

    core.enqueueLiveRow(2, 1.0f, 0);
    std::vector<float> post;
    float chokeDiff = 0.0f;
    const int blockSize = 30;
    for (int b = 0; b < 30; ++b) {
      std::vector<float> blk(blockSize * 2);
      core.renderBlock(blk.data(), blockSize);
      for (int i = 0; i < blockSize; ++i) {
        chokeDiff = std::max(chokeDiff, std::fabs(blk[i * 2] - p));
        p = blk[i * 2];
        post.push_back(blk[i * 2]);
      }
    }
    // 3 ms limiter look-ahead + 4.5 ms choke fade, then margin.
    float postTail = 0.0f;
    for (size_t i = 500; i < post.size(); ++i) postTail = std::max(postTail, std::fabs(post[i]));
    std::printf("    choke: level_before=%.3f max_step=%.4f tail_after_fade=%.5f\n", levelBefore, chokeDiff, postTail);
    CHECK(levelBefore > 0.3f, "hung hat should be audible before choke");
    CHECK(chokeDiff < 0.05f, "choke fade introduces a click");
    CHECK(postTail < 0.01f, "choked voice must be gone after the fade");
  }

  // --- 5c: transport stop fades instead of hard-cutting ---
  {
    EngineCore core(kSR);
    const int tone = createToneSound(core, 0.6f, kSR / 2, 0);
    core.setRowSound(0, tone, 0);
    core.setRowGain(0, 1.0f);
    core.enqueueLiveRow(0, 1.0f, 0);
    const int blockSize = 30;
    std::vector<float> blk(blockSize * 2);
    core.renderBlock(blk.data(), blockSize);
    core.requestPlay(true);
    core.renderBlock(blk.data(), blockSize);
    float stopDiff = 0.0f;
    float sPrev = blk[blockSize - 1];
    core.requestPlay(false);
    for (int b = 0; b < 40; ++b) {
      std::vector<float> next(blockSize * 2);
      core.renderBlock(next.data(), blockSize);
      for (int i = 0; i < blockSize; ++i) {
        stopDiff = std::max(stopDiff, std::fabs(next[i * 2] - sPrev));
        sPrev = next[i * 2];
      }
    }
    std::printf("    stop max sample-to-sample step=%.4f\n", stopDiff);
    CHECK(stopDiff < 0.05f, "stop fade introduces a click");
  }
}

static void testTraceQueue() {
  std::printf("[6] input-to-render trace queue\n");
  EngineCore core(kSR);
  setupSixRows(core);
  const int64_t t0 = std::chrono::duration_cast<std::chrono::nanoseconds>(
                         std::chrono::steady_clock::now().time_since_epoch())
                         .count();
  core.enqueueLiveRow(0, 1.0f, t0);
  std::vector<float> blk(128 * 2);
  core.renderBlock(blk.data(), 128);
  TraceEntry entries[8];
  const int n = core.drainTrace(entries, 8);
  CHECK(n == 1, "one trace entry expected");
  if (n == 1) {
    const double ms = static_cast<double>(entries[0].renderNs - entries[0].inputNs) / 1e6;
    std::printf("    entry: row=%d offset_frames=%d elapsed_ms=%.3f\n", entries[0].row, entries[0].blockOffsetFrames, ms);
    CHECK(entries[0].row == 0, "trace row");
    CHECK(entries[0].renderNs >= entries[0].inputNs, "render after input");
    CHECK(entries[0].blockOffsetFrames == 0, "live trigger starts at frame 0 of the next block");
  }
  CHECK(core.drainTrace(entries, 8) == 0, "queue drained");
}

static void testTempoChangeContinuity() {
  std::printf("[7] tempo change while playing stays finite and keeps time\n");
  EngineCore core(kSR);
  setupSixRows(core);
  std::vector<float> vel(kMaxRows * kSteps, 0.0f);
  for (int s = 0; s < kSteps; s += 4) vel[0 * kSteps + s] = 1.0f;
  std::vector<int> sem(kMaxRows * kSteps, 0), nud(kMaxRows * kSteps, 0);
  core.commitPattern(vel.data(), sem.data(), nud.data());
  core.setTempo(140.0f);
  core.requestPlay(true);
  std::vector<float> out;
  for (int b = 0; b < 400; ++b) {
    if (b == 150) core.setTempo(90.0f);
    std::vector<float> blk(256 * 2);
    core.renderBlock(blk.data(), 256);
    out.insert(out.end(), blk.begin(), blk.end());
  }
  bool finite = true;
  double peak = 0.0;
  for (float v : out) {
    if (!std::isfinite(v)) finite = false;
    peak = std::max(peak, static_cast<double>(std::fabs(v)));
  }
  std::vector<int> onsets = findOnsets(out);
  std::printf("    onsets=%zu finite=%s peak=%.3f currentStep=%d\n", onsets.size(), finite ? "yes" : "no", peak,
              core.currentStep());
  CHECK(finite, "tempo change must not produce NaN/Inf");
  CHECK(peak <= 0.9, "ceiling after tempo change");
  CHECK(onsets.size() >= 4, "pattern keeps triggering after tempo change");
  if (onsets.size() >= 4) {
    // After the switch to 90 BPM the gap between ticks 192 and 288 must be 96 ticks at 90 BPM.
    const int gap = onsets[3] - onsets[2];
    const double expectedGap = 96.0 * (kSR * 60.0 / (90.0 * 96.0));
    std::printf("    post-change onset gap=%d frames expected=%.1f\n", gap, expectedGap);
    CHECK(std::fabs(gap - expectedGap) <= 3.0, "tempo change timing");
  }
}

int main() {
  testOfflineOnsetAccuracy();
  testRealtimeBlockSizes();
  testLimiterAndFiniteness();
  testSilentAndTail();
  testClickFreeRetrigger();
  testTraceQueue();
  testTempoChangeContinuity();
  if (gFailures == 0) {
    std::printf("ALL ENGINE TESTS PASSED\n");
    return 0;
  }
  std::printf("%d ENGINE TEST(S) FAILED\n", gFailures);
  return 1;
}
