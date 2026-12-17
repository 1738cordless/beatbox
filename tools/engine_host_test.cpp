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
static const double kPi = 3.14159265358979323846;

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
    float s = value * static_cast<float>(std::sin(2.0 * kPi * 157.0 * i / kSR));
    if (i < ramp) s *= static_cast<float>(i) / ramp;
    if (i > frames - 1 - ramp) s *= static_cast<float>(frames - 1 - i) / ramp;
    pcm[i] = s;
  }
  core.loadSound(id, pcm.data(), frames, kSR, chokeGroup);
  return id;
}

// Pure sine fixture at an exact frequency (for pitch, filter and drive checks).
static int createSineSound(EngineCore& core, double freqHz, float value, int frames, int chokeGroup = 0) {
  const int id = core.createSound();
  std::vector<float> pcm(frames, 0.0f);
  const int ramp = 48;
  for (int i = 0; i < frames; ++i) {
    float s = value * static_cast<float>(std::sin(2.0 * kPi * freqHz * i / kSR));
    if (i < ramp) s *= static_cast<float>(i) / ramp;
    if (i > frames - 1 - ramp) s *= static_cast<float>(frames - 1 - i) / ramp;
    pcm[i] = s;
  }
  core.loadSound(id, pcm.data(), frames, kSR, chokeGroup);
  return id;
}

static void setupEightRows(EngineCore& core) {
  for (int r = 0; r < kMaxRows; ++r) {
    int group = 0;
    if (r == 3 || r == 4) group = 1;
    if (r == 5) group = 2;
    int id = createPulseSound(core, 0.5f, 2000, group);
    core.setRowSound(r, id, group);
    core.setRowGain(r, 1.0f);
    core.setRowMute(r, false);
  }
  core.setSong(nullptr, 0, false, 0);
}

struct Hit {
  int row;
  int step;
  float velocity;
  int semis;
  int nudge;
};

static void setPatternHits(EngineCore& core, int slot, const std::vector<Hit>& hits) {
  std::vector<float> vel(kMaxRows * kSteps, 0.0f);
  std::vector<int> sem(kMaxRows * kSteps, 0);
  std::vector<int> nud(kMaxRows * kSteps, 0);
  for (const Hit& h : hits) {
    const int idx = h.row * kSteps + h.step;
    vel[idx] = h.velocity;
    sem[idx] = h.semis;
    nud[idx] = h.nudge;
  }
  core.setPattern(slot, vel.data(), sem.data(), nud.data(), nullptr, 0);
}

static void setPatternSingleHit(EngineCore& core, int slot, int row, int step, float velocity, int semis,
                                int nudge) {
  setPatternHits(core, slot, {{row, step, velocity, semis, nudge}});
}

static void setPatternNotes(EngineCore& core, int slot, const std::vector<int>& notesFlat) {
  std::vector<float> vel(kMaxRows * kSteps, 0.0f);
  std::vector<int> sem(kMaxRows * kSteps, 0);
  std::vector<int> nud(kMaxRows * kSteps, 0);
  core.setPattern(slot, vel.data(), sem.data(), nud.data(), notesFlat.empty() ? nullptr : notesFlat.data(),
                  static_cast<int>(notesFlat.size()));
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

// Onset detector for sustained tonal fixtures: tracks a fast peak envelope
// (4 ms decay) so waveform zero crossings are not counted as separate hits.
static std::vector<int> findEnvelopeOnsets(const std::vector<float>& stereo, float threshold = 2e-3f) {
  std::vector<int> onsets;
  const int frames = static_cast<int>(stereo.size() / 2);
  const float decay = static_cast<float>(std::exp(-1.0 / (0.004 * kSR)));
  float env = 0.0f;
  bool above = false;
  for (int f = 0; f < frames; ++f) {
    const float v = std::max(std::fabs(stereo[f * 2]), std::fabs(stereo[f * 2 + 1]));
    env = v > env ? v : env * decay;
    if (!above && env > threshold) {
      onsets.push_back(f);
      above = true;
    } else if (above && env <= threshold * 0.2f) {
      above = false;
    }
  }
  return onsets;
}

// First and last frame whose stereo peak exceeds the threshold.
static bool findSoundingRange(const std::vector<float>& stereo, float threshold, int& first, int& last) {
  const int frames = static_cast<int>(stereo.size() / 2);
  first = -1;
  last = -1;
  for (int f = 0; f < frames; ++f) {
    const float v = std::max(std::fabs(stereo[f * 2]), std::fabs(stereo[f * 2 + 1]));
    if (v > threshold) {
      if (first < 0) first = f;
      last = f;
    }
  }
  return first >= 0;
}

static double maxAbsInRange(const std::vector<float>& stereo, int startFrame, int endFrame) {
  const int frames = static_cast<int>(stereo.size() / 2);
  startFrame = std::max(0, startFrame);
  endFrame = std::min(frames, endFrame);
  double m = 0.0;
  for (int f = startFrame; f < endFrame; ++f) {
    m = std::max(m, std::max(static_cast<double>(std::fabs(stereo[f * 2])),
                             static_cast<double>(std::fabs(stereo[f * 2 + 1]))));
  }
  return m;
}

// Zero-crossing frequency estimate on the left channel over [start, end).
static double estimateFreq(const std::vector<float>& stereo, int start, int end) {
  if (end <= start + 2) return 0.0;
  int crossings = 0;
  float prev = stereo[start * 2];
  for (int f = start + 1; f < end; ++f) {
    const float v = stereo[f * 2];
    if (prev < 0.0f && v >= 0.0f) crossings++;
    prev = v;
  }
  const double seconds = static_cast<double>(end - start) / kSR;
  return static_cast<double>(crossings) / seconds;
}

// Single-bin DFT magnitude at an exact frequency over [start, end).
static double dftMagnitude(const std::vector<float>& stereo, int start, int end, double freqHz) {
  const int n = end - start;
  if (n <= 0) return 0.0;
  double re = 0.0, im = 0.0;
  for (int i = 0; i < n; ++i) {
    const double w = 2.0 * kPi * freqHz * static_cast<double>(start + i) / kSR;
    const double x = stereo[(start + i) * 2];
    re += x * std::cos(w);
    im += x * std::sin(w);
  }
  return std::sqrt(re * re + im * im) * 2.0 / static_cast<double>(n);
}

// Renders through renderBlock with a schedule of changing block sizes.
static std::vector<float> renderWithVariableBlocks(EngineCore& core, const std::vector<int>& blockSizes,
                                                   int totalFrames) {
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
        setupEightRows(core);
        int nudge = (step % 3 == 0) ? 0 : ((step % 3 == 1) ? 5 : -4);
        setPatternSingleHit(core, 0, 0, step, 1.0f, 0, nudge);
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
    setupEightRows(core);
    setPatternHits(core, 0, {{0, 0, 1.0f, 0, 0}, {1, 3, 1.0f, 0, 0}, {2, 8, 1.0f, 0, 0}, {3, 15, 1.0f, 0, 0}});
    core.setTempo(133.0f);
    core.setSwing(60.0f);
    core.requestPlay(true);
    const int loops = 3;
    const int total = static_cast<int>(std::floor(loops * kLoopTicks * (kSR * 60.0 / (133.0 * 96.0)))) - 512;
    std::vector<float> out = renderWithVariableBlocks(core, sched, total);
    std::vector<int> onsets = findOnsets(out);

    struct Ev {
      int step;
      int row;
    };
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
  setupEightRows(core);
  std::vector<float> vel(kMaxRows * kSteps, 1.5f);
  std::vector<int> sem(kMaxRows * kSteps, 0), nud(kMaxRows * kSteps, 0);
  core.setPattern(0, vel.data(), sem.data(), nud.data(), nullptr, 0);
  std::vector<float> out;
  core.renderOffline(160.0f, 50.0f, 4, 0.25f, out);
  double peak = 0.0, sumSq = 0.0;
  bool finite = true;
  for (float v : out) {
    if (!std::isfinite(v)) {
      finite = false;
      break;
    }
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
  setupEightRows(core);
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
  setupEightRows(core);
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
  setupEightRows(core);
  std::vector<float> vel(kMaxRows * kSteps, 0.0f);
  for (int s = 0; s < kSteps; s += 4) vel[0 * kSteps + s] = 1.0f;
  std::vector<int> sem(kMaxRows * kSteps, 0), nud(kMaxRows * kSteps, 0);
  core.setPattern(0, vel.data(), sem.data(), nud.data(), nullptr, 0);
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

// ---------------------------------------------------------------------------
// v2 checks: 808 notes/slide, row DSP params, song arrangement, repeat, levels
// ---------------------------------------------------------------------------

static void testNoteGateTiming() {
  std::printf("[8] 808 note gate: note-on at startTick, note-off at startTick+lengthTicks then fades\n");
  EngineCore core(kSR);
  setupEightRows(core);
  const int tone = createSineSound(core, 220.0, 0.5f, kSR * 2);
  core.setRowSound(kBassRow, tone, 0);
  core.setRowGain(kBassRow, 1.0f);
  // startTick 48 (step 2), lengthTicks 48 -> note-off at tick 96.
  setPatternNotes(core, 0, {48, 48, 0, 0, 1000, 5});

  const double bpm = 140.0;
  const double fpt = kSR * 60.0 / (bpm * 96.0);
  std::vector<float> out;
  core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.4f, out);

  int first = -1, last = -1;
  const bool sounding = findSoundingRange(out, 2e-3f, first, last);
  CHECK(sounding, "808 note must be audible");
  if (!sounding) return;

  const int expectOn = static_cast<int>(std::llround(48 * fpt)) + kLimiterDelay + 2;
  const int expectOff = static_cast<int>(std::llround(96 * fpt)) + kLimiterDelay;
  const double releaseFrames = 25.0 * kSR / 1000.0; // default note-off fade
  const double onDev = first - expectOn;
  const double fadeEnd = last - expectOff; // should be close to releaseFrames
  const double playsFrames = last - first;
  const double expectedPlays = (96 - 48) * fpt + releaseFrames;
  std::printf("    on=%d (expected %d, dev=%.2f) last_audible=%d fade_len=%.0f frames (expected ~%.0f) "
              "sounding=%.0f frames (expected ~%.0f)\n",
              first, expectOn, onDev, last, fadeEnd, releaseFrames, playsFrames, expectedPlays);
  // The sine fixture itself crosses the 2e-3 detector threshold a few samples after its ramp begins.
  CHECK(std::fabs(onDev) <= 6.0, "note-on timing");
  CHECK(fadeEnd > releaseFrames * 0.85 && fadeEnd < releaseFrames * 1.15 + 60, "note-off fade length");
  CHECK(std::fabs(playsFrames - expectedPlays) < 80.0, "note gate duration");
  CHECK(maxAbsInRange(out, last + 400, last + 2000) < 1e-4, "808 must be silent after note-off fade");

  // releaseMs overrides the note-off fade length.
  core.setRowParams(kBassRow, 0, 0, 0, 80, 0, 0.0f, false);
  std::vector<float> out2;
  core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.4f, out2);
  int first2 = -1, last2 = -1;
  findSoundingRange(out2, 2e-3f, first2, last2);
  const double fade80 = last2 - expectOff;
  std::printf("    releaseMs=80 -> fade_len=%.0f frames (expected ~%.0f)\n", fade80, 80.0 * kSR / 1000.0);
  CHECK(fade80 > 80.0 * kSR / 1000.0 * 0.85 && fade80 < 80.0 * kSR / 1000.0 * 1.15 + 60,
        "releaseMs drives note-off fade");
}

static void testSlideRetarget() {
  std::printf("[9] 808 slide retargets pitch with a glide without retriggering\n");
  EngineCore core(kSR);
  setupEightRows(core);
  const int sine = createSineSound(core, 220.0, 0.5f, kSR * 3);
  core.setRowSound(kBassRow, sine, 0);
  core.setRowGain(kBassRow, 1.0f);
  // Note 0: tick 0, length 384 (full bar) at semis 0. Note 1: tick 96, length 144, semis +12, slide=1.
  setPatternNotes(core, 0, {0, 384, 0, 0, 1000, 5, 96, 144, 12, 1, 1000, 5});

  const double bpm = 140.0;
  const double fpt = kSR * 60.0 / (bpm * 96.0);
  std::vector<float> out;
  core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.2f, out);

  const auto f = [&](double tick) { return static_cast<int>(std::llround(tick * fpt)) + kLimiterDelay; };
  int first = -1, last = -1;
  const bool sounding = findSoundingRange(out, 2e-3f, first, last);
  CHECK(sounding, "slid 808 must be audible");
  if (!sounding) return;

  const int beforeStart = f(24), beforeEnd = f(84);
  // Glide is ~35 ms (~7.8 ticks), window measured from tick 112 to tick 232.
  const int afterStart = f(112), afterEnd = f(232);
  const double fBefore = estimateFreq(out, beforeStart, beforeEnd);
  const double fAfter = estimateFreq(out, afterStart, afterEnd);
  // If the voice retriggered, its 0.5 ms attack ramp would show up as a dip
  // toward zero in this envelope; a glide keeps the envelope near full level.
  const double envelopeMin = [&]() {
    double m = 1e9;
    for (int w = first + 200; w + 1000 < afterEnd - 500; w += 500) {
      m = std::min(m, maxAbsInRange(out, w, w + 1000));
    }
    return m;
  }();
  std::printf("    freq before=%.1f Hz after=%.1f Hz ratio=%.3f; min 1000-frame envelope=%.3f (no retrigger dip); "
              "first sample=%d (expected ~%d)\n",
              fBefore, fAfter, fAfter / std::max(1.0, fBefore), envelopeMin, first, f(0) + 5);
  CHECK(std::fabs(fBefore - 220.0) < 12.0, "808 pitch before slide");
  CHECK(std::fabs(fAfter - 440.0) < 22.0, "808 pitch after slide");
  CHECK(fAfter / std::max(1.0, fBefore) > 1.9, "slide ratio");
  CHECK(envelopeMin > 0.3, "slide must not introduce a new attack dip");
  CHECK(std::fabs(first - (f(0) + 5)) <= 6.0, "first note timing");
  // The note-off at tick 240 (96+144) releases the slid voice.
  const int expectOff = f(240);
  std::printf("    release start~%d last_audible=%d (off+25ms fade=%d)\n", expectOff, last,
              expectOff + 25 * kSR / 1000);
  CHECK(last > expectOff + 25 * kSR / 1000 * 0.85 && last < expectOff + 25 * kSR / 1000 * 1.15 + 60,
        "slid 808 note-off timing");
  CHECK(maxAbsInRange(out, last + 400, last + 2000) < 1e-4, "slid 808 silent after note-off");
}

static void testTrimAndReverse() {
  std::printf("[10] trim start offset and reverse playback\n");
  const double bpm = 140.0;
  const double fpt = kSR * 60.0 / (bpm * 96.0);

  // --- 10a: trim skips the silent head of a sample ---
  {
    EngineCore core(kSR);
    setupEightRows(core);
    const int len = 4800;
    const int id = core.createSound();
    std::vector<float> pcm(len, 0.0f);
    for (int i = 2400; i < len; ++i) {
      float s = 0.5f * static_cast<float>(std::sin(2.0 * kPi * 440.0 * i / kSR));
      if (i > len - 1 - 48) s *= static_cast<float>(len - 1 - i) / 48;
      pcm[i] = s;
    }
    core.loadSound(id, pcm.data(), len, kSR, 0);
    core.setRowSound(0, id, 0);
    setPatternSingleHit(core, 0, 0, 0, 1.0f, 0, 0);

    std::vector<float> plain, trimmed;
    core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.05f, plain);
    std::vector<int> onPlain = findOnsets(plain);
    // trimMs 50 = 2400 frames, exactly the silent head.
    core.setRowParams(0, 0, 50, 0, 0, 0, 0.0f, false);
    core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.05f, trimmed);
    std::vector<int> onTrim = findOnsets(trimmed);
    CHECK(onPlain.size() == 1 && onTrim.size() == 1, "one onset each");
    if (!onPlain.empty() && !onTrim.empty()) {
      const double trimShift = onPlain[0] - onTrim[0];
      std::printf("    trim: onset plain=%d trimmed=%d shift=%d frames (expected ~2400)\n", onPlain[0], onTrim[0],
                  static_cast<int>(trimShift));
      CHECK(std::fabs(trimShift - 2400.0) <= 3.0, "trim start offset");
      CHECK(std::fabs(onTrim[0] - (kLimiterDelay + 2)) <= 1.5, "trimmed onset at start of bar");
    }
  }

  // --- 10b: reverse plays the sample from its end backwards ---
  {
    EngineCore core(kSR);
    setupEightRows(core);
    const int len = 4800;
    const int id = core.createSound();
    std::vector<float> pcm(len, 0.0f);
    for (int i = 0; i < 1000; ++i) {
      float s = 0.5f * static_cast<float>(std::sin(2.0 * kPi * 440.0 * i / kSR));
      if (i < 48) s *= static_cast<float>(i) / 48;
      pcm[i] = s;
    }
    core.loadSound(id, pcm.data(), len, kSR, 0);
    core.setRowSound(0, id, 0);
    setPatternSingleHit(core, 0, 0, 0, 1.0f, 0, 0);

    std::vector<float> forward, backward;
    core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.05f, forward);
    std::vector<int> onFwd = findOnsets(forward);
    core.setRowParams(0, 0, 0, 0, 0, 0, 0.0f, true);
    core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.05f, backward);
    std::vector<int> onRev = findOnsets(backward);
    CHECK(onFwd.size() == 1 && onRev.size() == 1, "one onset each (reverse)");
    if (!onFwd.empty() && !onRev.empty()) {
      const double shift = onRev[0] - onFwd[0];
      // Tone occupies source frames 0..999; reversed playback starts at len-1, so
      // the tone is reached after 4800-1000 = 3800 frames.
      std::printf("    reverse: onset forward=%d reversed=%d shift=%d frames (expected ~3800)\n", onFwd[0], onRev[0],
                  static_cast<int>(shift));
      CHECK(std::fabs(shift - 3800.0) <= 8.0, "reverse start offset");
    }
  }
}

static void testLowPassCutoff() {
  std::printf("[11] per-voice low-pass cutoff attenuates a high-frequency fixture\n");
  EngineCore core(kSR);
  setupEightRows(core);
  const int hf = createSineSound(core, 8000.0, 0.5f, 4800);
  core.setRowSound(0, hf, 0);
  setPatternSingleHit(core, 0, 0, 0, 1.0f, 0, 0);

  const int a = 2000, b = 4500; // well inside the 4800-frame voice, past the limiter delay
  auto rms = [&](const std::vector<float>& out) {
    double sum = 0.0;
    for (int i = a; i < b; ++i) {
      const double v = out[i * 2];
      sum += v * v;
    }
    return std::sqrt(sum / (b - a));
  };

  std::vector<float> bypass;
  core.renderOffline(140.0f, 50.0f, 1, 0.05f, bypass);
  core.setRowParams(0, 0, 0, 0, 0, 500, 0.0f, false);
  std::vector<float> filtered;
  core.renderOffline(140.0f, 50.0f, 1, 0.05f, filtered);

  const double rmsBypass = rms(bypass);
  const double rmsFiltered = rms(filtered);
  const double ratio = rmsFiltered / std::max(1e-9, rmsBypass);
  const double ratioDb = 20.0 * std::log10(std::max(1e-9, ratio));
  std::printf("    rms bypass=%.4f cutoff500=%.5f ratio=%.4f (%.1f dB)\n", rmsBypass, rmsFiltered, ratio, ratioDb);
  CHECK(rmsBypass > 0.1, "HF fixture should be loud when bypassed");
  CHECK(ratio < 0.05, "cutoff must attenuate the 8 kHz fixture strongly");
}

static void testDriveHarmonics() {
  std::printf("[12] drive adds harmonics and stays finite\n");
  EngineCore core(kSR);
  setupEightRows(core);
  const int sine = createSineSound(core, 220.0, 0.5f, 12000);
  core.setRowSound(0, sine, 0);
  setPatternSingleHit(core, 0, 0, 0, 1.0f, 0, 0);

  const int a = 2000, b = 8000;
  auto analyze = [&](float drive, double& fundamental, double& h3, double& h5, double& ratio) {
    core.setRowParams(0, 0, 0, 0, 0, 0, drive, false);
    std::vector<float> out;
    core.renderOffline(140.0f, 50.0f, 1, 0.05f, out);
    fundamental = dftMagnitude(out, a, b, 220.0);
    h3 = dftMagnitude(out, a, b, 660.0);
    h5 = dftMagnitude(out, a, b, 1100.0);
    ratio = h3 / std::max(1e-9, fundamental);
    bool finite = true;
    for (float v : out) {
      if (!std::isfinite(v)) finite = false;
    }
    CHECK(finite, "drive output must be finite");
  };

  double f0 = 0, h30 = 0, h50 = 0, r0 = 0;
  double f1 = 0, h31 = 0, h51 = 0, r1 = 0;
  analyze(0.0f, f0, h30, h50, r0);
  analyze(0.8f, f1, h31, h51, r1);
  std::printf("    drive=0.0: fundamental=%.4f h3=%.5f (h3/f=%.4f)\n", f0, h30, r0);
  std::printf("    drive=0.8: fundamental=%.4f h3=%.5f (h3/f=%.4f) h5=%.5f\n", f1, h31, r1, h51);
  CHECK(r0 < 0.01, "drive=0 should be clean");
  CHECK(r1 > 0.05, "drive should add 3rd harmonic");
  CHECK(r1 > r0 * 10.0, "drive increases harmonic content");
}

static void testSongArrangement() {
  std::printf("[13] song arrangement order, silent bar, activePattern and offline song length\n");
  EngineCore core(kSR);
  setupEightRows(core);
  setPatternSingleHit(core, 0, 0, 0, 1.0f, 0, 0);
  setPatternHits(core, 1, {{0, 0, 1.0f, 0, 0}, {0, 4, 1.0f, 0, 0}});
  const int order[3] = {0, 1, -1};
  core.setSong(order, 3, true, 0);

  const double bpm = 140.0;
  const double fpt = kSR * 60.0 / (bpm * 96.0);
  const int loops = 2;
  const float tail = 0.25f;
  std::vector<float> out;
  const int totalFrames = core.renderOffline(static_cast<float>(bpm), 50.0f, loops, tail, out);

  const long long expectBody = std::llround(static_cast<double>(loops) * 3 * kLoopTicks * fpt);
  const long long expectTail = std::llround(static_cast<double>(tail) * kSR);
  std::printf("    song render frames=%d expected=%lld (body=%lld tail=%lld)\n", totalFrames,
              expectBody + expectTail, expectBody, expectTail);
  CHECK(out.size() / 2 == static_cast<size_t>(expectBody + expectTail), "offline song length");
  CHECK(totalFrames == static_cast<int>(expectBody + expectTail), "renderOffline return length");

  // Per 3-bar loop: bar0 (pattern A) tick 0, bar1 (pattern B) ticks 384+0 and 384+96, bar2 silent.
  const double ticks[] = {0, 384, 480, 1152, 1536, 1632};
  std::vector<int> onsets = findOnsets(out);
  CHECK(onsets.size() == 6, "song onsets");
  double maxDev = 0.0;
  if (onsets.size() == 6) {
    for (int i = 0; i < 6; ++i) {
      const double exp = expectedFrame(ticks[i], bpm, kSR) + kLimiterDelay + 2;
      maxDev = std::max(maxDev, std::fabs(onsets[i] - exp));
      CHECK(std::fabs(onsets[i] - exp) <= 1.5, "song event frame");
    }
  }
  std::printf("    song onsets=%zu max_deviation=%.2f frames (order A,B,-1 x2)\n", onsets.size(), maxDev);

  // --- 13b: activePattern switching in pattern mode, and empty song fallback ---
  core.setSong(nullptr, 0, false, 0);
  std::vector<float> pat0;
  core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.05f, pat0);
  std::vector<int> on0 = findOnsets(pat0);
  core.setSong(nullptr, 0, false, 1);
  std::vector<float> pat1;
  core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.05f, pat1);
  std::vector<int> on1 = findOnsets(pat1);
  core.setSong(nullptr, 0, true, 1); // songMode with songLen==0 falls back to activePattern
  std::vector<float> fallback;
  core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.05f, fallback);
  std::vector<int> onFb = findOnsets(fallback);
  CHECK(on0.size() == 1 && on1.size() == 2 && onFb.size() == 2, "activePattern onset counts");
  if (on0.size() == 1 && on1.size() == 2 && onFb.size() == 2) {
    const double dev0 = on0[0] - (expectedFrame(0, bpm, kSR) + kLimiterDelay + 2);
    const double dev1a = on1[0] - (expectedFrame(0, bpm, kSR) + kLimiterDelay + 2);
    const double dev1b = on1[1] - (expectedFrame(96, bpm, kSR) + kLimiterDelay + 2);
    const double devFb = onFb[1] - (expectedFrame(96, bpm, kSR) + kLimiterDelay + 2);
    std::printf("    activePattern: p0 onsets=%zu dev=%.2f; p1 onsets=%zu devs=%.2f,%.2f; "
                "empty-song fallback onsets=%zu dev=%.2f\n",
                on0.size(), dev0, on1.size(), dev1a, dev1b, onFb.size(), devFb);
    CHECK(std::fabs(dev0) <= 1.5, "pattern 0 timing");
    CHECK(std::fabs(dev1a) <= 1.5 && std::fabs(dev1b) <= 1.5, "pattern 1 timing");
    CHECK(std::fabs(devFb) <= 1.5, "empty-song fallback timing");
  }
}

static void testNoteRepeat() {
  std::printf("[14] note repeat: 24-tick grid while playing, 24-tick free-run while stopped, quiet trace\n");
  const double bpm = 140.0;
  const double fpt = kSR * 60.0 / (bpm * 96.0);

  // --- 14a: playing, repeat on row 2 with an empty pattern ---
  {
    EngineCore core(kSR);
    setupEightRows(core);
    core.setRowRepeat(2, true);
    core.setTempo(static_cast<float>(bpm));
    core.setSwing(50.0f);
    core.requestPlay(true);
    const int total = static_cast<int>(std::llround(kLoopTicks * fpt)) - 256;
    std::vector<float> out = renderWithVariableBlocks(core, {256, 128, 192, 64}, total);
    std::vector<int> onsets = findOnsets(out);
    double maxDev = 0.0;
    CHECK(onsets.size() == 16, "repeat should fire on all 16 grid steps of one bar");
    if (onsets.size() == 16) {
      for (int s = 0; s < 16; ++s) {
        const double exp = expectedFrame(s * kTicksPerStep, bpm, kSR) + kLimiterDelay + 2;
        maxDev = std::max(maxDev, std::fabs(onsets[s] - exp));
        CHECK(std::fabs(onsets[s] - exp) <= 1.5, "repeat grid timing");
      }
    }
    TraceEntry entries[8];
    const int traceN = core.drainTrace(entries, 8);
    std::printf("    playing: onsets=%zu max_deviation=%.2f frames, trace_entries=%d (must be 0)\n", onsets.size(),
                maxDev, traceN);
    CHECK(traceN == 0, "repeat triggers must not spam the trace ring");
  }

  // --- 14b: stopped, repeat row 4 free-runs anchored at 120 BPM ---
  {
    EngineCore core(kSR);
    setupEightRows(core);
    core.setTempo(120.0f);
    core.setRowRepeat(4, true);
    const double fpt120 = kSR * 60.0 / (120.0 * 96.0); // 250 frames/tick, 6000 frames per 24 ticks
    const int total = kSR; // 1 second
    std::vector<float> out = renderWithVariableBlocks(core, {256, 128, 512, 96}, total);
    std::vector<int> onsets = findOnsets(out);
    std::vector<int> gaps;
    for (size_t i = 1; i < onsets.size(); ++i) gaps.push_back(onsets[i] - onsets[i - 1]);
    const double expectGap = 24.0 * fpt120;
    double worstGapDev = 0.0;
    for (int g : gaps) worstGapDev = std::max(worstGapDev, std::fabs(g - expectGap));
    std::printf("    stopped: onsets=%zu first=%d gap[0]=%d (expected %.1f) worst_gap_dev=%.2f frames\n",
                onsets.size(), onsets.empty() ? -1 : onsets[0], gaps.empty() ? -1 : gaps[0], expectGap, worstGapDev);
    CHECK(onsets.size() == 8, "8 free-run repeat hits in [0, 48000) frames at 120 BPM");
    if (!onsets.empty()) CHECK(onsets[0] <= kLimiterDelay + 4, "free-run anchored when flag turns on");
    CHECK(worstGapDev <= 1.5, "free-run grid spacing");
  }
}

static void testLevels() {
  std::printf("[15] per-row levels reflect the last rendered block\n");
  EngineCore core(kSR);
  setupEightRows(core);
  setPatternSingleHit(core, 0, 3, 0, 1.0f, 0, 0);
  core.setTempo(140.0f);
  core.requestPlay(true);
  std::vector<float> blk(256 * 2);
  float levels[kMaxRows];
  core.renderBlock(blk.data(), 256);
  core.getLevels(levels);
  float peakRow3 = 0.0f, maxOther = 0.0f;
  for (int r = 0; r < kMaxRows; ++r) {
    if (r == 3)
      peakRow3 = levels[r];
    else
      maxOther = std::max(maxOther, levels[r]);
  }
  std::printf("    block0: row3_level=%.4f other_rows_max=%.5f\n", peakRow3, maxOther);
  CHECK(peakRow3 > 0.3f && peakRow3 <= 0.9001f, "active row level");
  CHECK(maxOther == 0.0f, "silent rows must report 0");

  // After stopping and letting the stop fade + sound finish, levels settle to 0.
  core.requestPlay(false);
  for (int b = 0; b < 20; ++b) {
    core.renderBlock(blk.data(), 256);
  }
  core.getLevels(levels);
  float maxAfter = 0.0f;
  for (int r = 0; r < kMaxRows; ++r) maxAfter = std::max(maxAfter, levels[r]);
  std::printf("    after stop + decay: max_level=%.6f\n", maxAfter);
  CHECK(maxAfter == 0.0f, "silent block must report zero levels");
}

static void testCurrentBar() {
  std::printf("[16] currentBar: -1 stopped, 0 in pattern mode, bar index within the song loop\n");
  EngineCore core(kSR);
  setupEightRows(core);
  setPatternSingleHit(core, 0, 0, 0, 1.0f, 0, 0);
  setPatternSingleHit(core, 1, 1, 0, 1.0f, 0, 0);
  const int order[3] = {0, 1, -1};
  core.setSong(order, 3, true, 0);
  core.setTempo(140.0f);
  CHECK(core.currentBar() == -1, "currentBar starts at -1");

  const double fpt = kSR * 60.0 / (140.0 * 96.0);
  const long long barFrames = std::llround(kLoopTicks * fpt);
  std::vector<float> blk(256 * 2);
  core.requestPlay(true);
  long long total = 0;
  int barAfterFirstBlock = -99;
  int barInBar1 = -99, barInBar2 = -99, stepSeen = -99;
  bool gotFirst = false;
  const long long limit = barFrames * 3 + barFrames / 2;
  while (total < limit) {
    core.renderBlock(blk.data(), 256);
    total += 256;
    if (!gotFirst) {
      barAfterFirstBlock = core.currentBar();
      gotFirst = true;
    }
    if (barInBar1 == -99 && total >= barFrames + barFrames / 2) {
      barInBar1 = core.currentBar();
      stepSeen = core.currentStep();
    }
    if (barInBar2 == -99 && total >= 2 * barFrames + barFrames / 2) {
      barInBar2 = core.currentBar();
    }
  }
  // Over 3.5 bars we wrapped back into bar 0 of the loop.
  const int barAtWrap = core.currentBar();
  std::printf("    first_block_bar=%d bar1=%d bar2=%d step_in_bar1=%d bar_after_wrap=%d\n", barAfterFirstBlock,
              barInBar1, barInBar2, stepSeen, barAtWrap);
  CHECK(barAfterFirstBlock == 0, "bar 0 at start of song");
  CHECK(barInBar1 == 1, "bar 1 after one bar");
  CHECK(barInBar2 == 2, "bar 2 after two bars");
  CHECK(barAtWrap == 0, "song loop wraps back to bar 0");
  CHECK(stepSeen >= 0 && stepSeen < kSteps, "currentStep stays within 0..15");

  core.requestPlay(false);
  core.renderBlock(blk.data(), 256);
  std::printf("    stopped: bar=%d step=%d\n", core.currentBar(), core.currentStep());
  CHECK(core.currentBar() == -1, "currentBar -1 when stopped");
  CHECK(core.currentStep() == -1, "currentStep -1 when stopped");

  // Pattern mode reports bar 0.
  core.setSong(order, 3, false, 0);
  core.requestPlay(true);
  for (int b = 0; b < 200; ++b) core.renderBlock(blk.data(), 256);
  std::printf("    pattern mode: bar=%d step=%d\n", core.currentBar(), core.currentStep());
  CHECK(core.currentBar() == 0, "pattern mode reports bar 0");
}

// ---------------------------------------------------------------------------
// v2.1 checks: per-row piano-roll notes (6-int records)
// ---------------------------------------------------------------------------

static void testNonBassNoteOneShot() {
  std::printf("[17] non-bass note: one-shot at note-on frame, pitch-shifted, ignores length/slide, honours mute\n");
  const double bpm = 140.0;
  const double fpt = kSR * 60.0 / (bpm * 96.0);
  EngineCore core(kSR);
  setupEightRows(core);
  const int sine = createSineSound(core, 220.0, 0.5f, kSR * 2);
  core.setRowSound(0, sine, 0);
  core.setRowGain(0, 1.0f);
  // Row param +4 semitones plus note semis +8 = +12 -> 440 Hz.
  core.setRowParams(0, 4, 0, 0, 0, 0, 0.0f, false);
  // startTick 48, length 48 (would gate off at tick 96), slide=1 ignored on row 0.
  setPatternNotes(core, 0, {48, 48, 8, 1, 1000, 0});

  std::vector<float> out;
  core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.4f, out);

  std::vector<int> onsets = findEnvelopeOnsets(out);
  CHECK(onsets.size() == 1, "one-shot note must fire exactly once");
  if (!onsets.empty()) {
    const double expOn = std::llround(48 * fpt) + kLimiterDelay + 2;
    const double dev = onsets[0] - expOn;
    std::printf("    onset=%d expected=%.0f dev=%.2f; onsets=%zu\n", onsets[0], expOn, dev, onsets.size());
    CHECK(std::fabs(dev) <= 6.0, "non-bass note timing");
  }
  int first = -1, last = -1;
  const bool sounding = findSoundingRange(out, 2e-3f, first, last);
  CHECK(sounding, "non-bass note must be audible");
  if (sounding) {
    const int onFrame = static_cast<int>(std::llround(48 * fpt)) + kLimiterDelay;
    const int offFrame = static_cast<int>(std::llround(96 * fpt)) + kLimiterDelay;
    const double freq = estimateFreq(out, onFrame + 2500, onFrame + 8500);
    // The 2 s fixture keeps playing long past the nominal note-off at tick 96.
    const double afterOff = maxAbsInRange(out, offFrame + 3000, offFrame + 15000);
    std::printf("    freq=%.1f Hz (expected ~440) last_audible=%d off_frame=%d level_after_off=%.3f\n", freq,
                last, offFrame, afterOff);
    CHECK(std::fabs(freq - 440.0) < 22.0, "note pitch = row params + note semis");
    CHECK(afterOff > 0.1, "non-bass notes ignore length and note-off");
  }

  // Muted row suppresses the note.
  core.setRowMute(0, true);
  std::vector<float> muted;
  core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.1f, muted);
  double mutedPeak = 0.0;
  for (float v : muted) mutedPeak = std::max(mutedPeak, static_cast<double>(std::fabs(v)));
  CHECK(mutedPeak == 0.0, "muted row must not sound for a non-bass note");
  core.setRowMute(0, false);

  // Malformed notes payload (not a multiple of 6 ints) is rejected.
  {
    std::vector<float> vel(kMaxRows * kSteps, 0.0f);
    std::vector<int> sem(kMaxRows * kSteps, 0), nud(kMaxRows * kSteps, 0);
    const int bad[] = {0, 48, 0, 0, 1000, 0, 1};
    core.setPattern(0, vel.data(), sem.data(), nud.data(), bad, 7);
    std::vector<float> malformed;
    core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.05f, malformed);
    double peak = 0.0;
    for (float v : malformed) peak = std::max(peak, static_cast<double>(std::fabs(v)));
    CHECK(peak == 0.0, "notesLen not a multiple of 6 must be ignored");
  }
}

static void testMixedRowNotesInOneBar() {
  std::printf("[18] offline: non-bass notes on two rows plus a gated 808 note in the same bar\n");
  const double bpm = 140.0;
  const double fpt = kSR * 60.0 / (bpm * 96.0);
  EngineCore core(kSR);
  setupEightRows(core);
  const int len = kSR * 3;
  const int s0 = createSineSound(core, 220.0, 0.5f, len);
  const int s1 = createSineSound(core, 330.0, 0.5f, len);
  const int sb = createSineSound(core, 110.0, 0.5f, len);
  core.setRowSound(0, s0, 0);
  core.setRowSound(1, s1, 0);
  core.setRowSound(kBassRow, sb, 0);
  for (int r : {0, 1, kBassRow}) core.setRowGain(r, 1.0f);
  // Row 0 at tick 0, row 1 at tick 24, gated 808 at tick 48 for the rest of the bar.
  setPatternNotes(core, 0, {0, 384, 0, 0, 1000, 0, 24, 384, 0, 0, 1000, 1, 48, 336, 0, 0, 1000, 5});

  std::vector<float> out;
  core.renderOffline(static_cast<float>(bpm), 50.0f, 1, 0.2f, out);

  const auto frameAt = [&](double tick) {
    return static_cast<int>(std::llround(tick * fpt)) + kLimiterDelay;
  };
  // Before tick 24: only row 0 (220 Hz).
  const int w1a = frameAt(4), w1b = frameAt(22);
  const double a220 = dftMagnitude(out, w1a, w1b, 220.0);
  const double a330 = dftMagnitude(out, w1a, w1b, 330.0);
  const double a110 = dftMagnitude(out, w1a, w1b, 110.0);
  // Between tick 24 and 48: row 0 plus row 1 (220 + 330 Hz).
  const int w2a = frameAt(28), w2b = frameAt(46);
  const double b220 = dftMagnitude(out, w2a, w2b, 220.0);
  const double b330 = dftMagnitude(out, w2a, w2b, 330.0);
  const double b110 = dftMagnitude(out, w2a, w2b, 110.0);
  // After tick 56: all three rows sound together.
  const int w3a = frameAt(56), w3b = frameAt(120);
  const double c220 = dftMagnitude(out, w3a, w3b, 220.0);
  const double c330 = dftMagnitude(out, w3a, w3b, 330.0);
  const double c110 = dftMagnitude(out, w3a, w3b, 110.0);
  std::printf("    w1(220=%.3f 330=%.3f 110=%.3f) w2(%.3f %.3f %.3f) w3(%.3f %.3f %.3f)\n", a220, a330, a110, b220,
              b330, b110, c220, c330, c110);
  CHECK(a220 > 0.25, "row 0 note present at bar start");
  CHECK(a330 < 0.06, "row 1 note not yet started");
  CHECK(a110 < 0.06, "bass note not yet started");
  CHECK(b220 > 0.25 && b330 > 0.25, "row 0 and row 1 notes both present");
  CHECK(b110 < 0.06, "bass note not yet started at tick 28");
  CHECK(c220 > 0.2 && c330 > 0.2 && c110 > 0.2, "all three row notes sound together");
  CHECK(maxAbsInRange(out, 0, out.size() / 2) <= 0.901, "mixed row notes stay under limiter ceiling");
}

static void testRealtimeNonBassNotes() {
  std::printf("[19] realtime renderBlock: non-bass note via variable blocks, pitch-shifted, alongside a pattern hit\n");
  const double bpm = 140.0;
  const double fpt = kSR * 60.0 / (bpm * 96.0);
  EngineCore core(kSR);
  setupEightRows(core);
  const int sine = createSineSound(core, 220.0, 0.5f, kSR * 2);
  core.setRowSound(2, sine, 0);
  core.setRowGain(2, 1.0f);
  // Row 3 gets a short pulse hit at step 0; row 2 gets a +12 semitone note at tick 48.
  std::vector<float> vel(kMaxRows * kSteps, 0.0f);
  vel[3 * kSteps + 0] = 1.0f;
  std::vector<int> sem(kMaxRows * kSteps, 0), nud(kMaxRows * kSteps, 0);
  const std::vector<int> notes = {48, 48, 12, 0, 1000, 2};
  core.setPattern(0, vel.data(), sem.data(), nud.data(), notes.data(), static_cast<int>(notes.size()));
  core.setTempo(static_cast<float>(bpm));
  core.setSwing(50.0f);
  core.requestPlay(true);

  const int total = static_cast<int>(std::llround(70 * fpt)) + kLimiterDelay + 64;
  std::vector<float> out = renderWithVariableBlocks(core, {77, 128, 192, 64, 256}, total);
  std::vector<int> onsets = findEnvelopeOnsets(out);
  std::printf("    onsets=%zu\n", onsets.size());
  CHECK(onsets.size() == 2, "pattern hit plus non-bass note");
  if (onsets.size() == 2) {
    const double expHit = kLimiterDelay + 2;
    const double expNote = std::llround(48 * fpt) + kLimiterDelay + 2;
    std::printf("    hit dev=%.2f note dev=%.2f frames\n", onsets[0] - expHit, onsets[1] - expNote);
    CHECK(std::fabs(onsets[0] - expHit) <= 3.0, "pattern hit timing alongside notes");
    CHECK(std::fabs(onsets[1] - expNote) <= 6.0, "realtime non-bass note timing");
  }
  const int fa = static_cast<int>(std::llround(52 * fpt)) + kLimiterDelay;
  const int fb = static_cast<int>(std::llround(66 * fpt)) + kLimiterDelay;
  const double freq = estimateFreq(out, fa, fb);
  std::printf("    note freq=%.1f Hz (expected ~440)\n", freq);
  CHECK(std::fabs(freq - 440.0) < 22.0, "realtime non-bass note pitch");
}

int main() {
  testOfflineOnsetAccuracy();
  testRealtimeBlockSizes();
  testLimiterAndFiniteness();
  testSilentAndTail();
  testClickFreeRetrigger();
  testTraceQueue();
  testTempoChangeContinuity();
  testNoteGateTiming();
  testSlideRetarget();
  testTrimAndReverse();
  testLowPassCutoff();
  testDriveHarmonics();
  testSongArrangement();
  testNoteRepeat();
  testLevels();
  testCurrentBar();
  testNonBassNoteOneShot();
  testMixedRowNotesInOneBar();
  testRealtimeNonBassNotes();
  if (gFailures == 0) {
    std::printf("ALL ENGINE TESTS PASSED\n");
    return 0;
  }
  std::printf("%d ENGINE TEST(S) FAILED\n", gFailures);
  return 1;
}
