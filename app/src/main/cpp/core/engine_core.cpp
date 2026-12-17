#include "core/engine_core.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>

namespace beatbox {
namespace {

constexpr float kMasterGain = 0.9f;
constexpr float kPiF = 3.14159265358979f;
constexpr int kMaxSchedEvents = 1024;

int64_t nowMonotonicNs() {
  // steady_clock is CLOCK_MONOTONIC on Android, the same base as input event times.
  return std::chrono::duration_cast<std::chrono::nanoseconds>(
             std::chrono::steady_clock::now().time_since_epoch())
      .count();
}

float clampf(float v, float lo, float hi) { return v < lo ? lo : (v > hi ? hi : v); }
int clampi(int v, int lo, int hi) { return v < lo ? lo : (v > hi ? hi : v); }

} // namespace

// ---------------------------------------------------------------------------
// Limiter: stereo-linked look-ahead peak limiter with a -1 dBFS ceiling.
//  1. Required gain g = min(1, threshold / peak) is tracked over the last
//     (look-ahead + 1) frames with a monotonic deque, so the gain has already
//     dropped when a peak reaches the output.
//  2. A slow release envelope rises back toward unity.
//  3. A short attack smoother spreads each gain drop over ~1 ms so it never
//     steps hard, while still settling before the delayed peak arrives.
// ---------------------------------------------------------------------------

void Limiter::prepare(int sampleRate) {
  sampleRate_ = sampleRate > 0 ? sampleRate : 48000;
  delayLen_ = std::max(1, sampleRate_ * 3 / 1000); // 3 ms look-ahead
  delayL_.assign(delayLen_, 0.0f);
  delayR_.assign(delayLen_, 0.0f);
  writeIdx_ = 0;
  window_ = delayLen_ + 1;
  control_ = 1.0f;
  smooth_ = 1.0f;
  sampleIndex_ = 0;
  dqHead_ = 0;
  dqCount_ = 0;
  dqVal_.assign(static_cast<size_t>(window_) + 1, 1.0f);
  dqFrame_.assign(static_cast<size_t>(window_) + 1, 0);
  // Smooth gain reductions over ~1/8 of the look-ahead window (~0.4 ms).
  attackCoef_ = std::exp(-8.0f / static_cast<float>(delayLen_));
  releaseCoef_ = std::exp(-1.0f / (0.140f * sampleRate_));
  threshold_ = 0.89f;
}

void Limiter::reset() {
  std::fill(delayL_.begin(), delayL_.end(), 0.0f);
  std::fill(delayR_.begin(), delayR_.end(), 0.0f);
  writeIdx_ = 0;
  control_ = 1.0f;
  smooth_ = 1.0f;
  sampleIndex_ = 0;
  dqHead_ = 0;
  dqCount_ = 0;
}

void Limiter::process(float* x, int frames) {
  if (delayLen_ <= 0) return;
  const int cap = window_ + 1;
  for (int i = 0; i < frames; ++i) {
    const float inL = x[i * 2];
    const float inR = x[i * 2 + 1];
    const float peak = std::max(std::fabs(inL), std::fabs(inR));
    const float g = peak > threshold_ ? threshold_ / peak : 1.0f;

    const int n = sampleIndex_++;
    // Monotonic deque of (frame, gain) over the last window_ frames.
    while (dqCount_ > 0) {
      const int last = (dqHead_ + dqCount_ - 1) % cap;
      if (dqVal_[last] >= g) {
        dqCount_--;
      } else {
        break;
      }
    }
    {
      const int slot = (dqHead_ + dqCount_) % cap;
      dqVal_[slot] = g;
      dqFrame_[slot] = n;
      dqCount_++;
    }
    while (dqCount_ > 0 && dqFrame_[dqHead_] <= n - window_) {
      dqHead_ = (dqHead_ + 1) % cap;
      dqCount_--;
    }
    const float minGain = dqCount_ > 0 ? dqVal_[dqHead_] : 1.0f;

    if (minGain < control_) {
      control_ = minGain;
    } else {
      control_ = minGain + (control_ - minGain) * releaseCoef_;
    }
    smooth_ = control_ + (smooth_ - control_) * attackCoef_;

    const float delayedL = delayL_[writeIdx_];
    const float delayedR = delayR_[writeIdx_];
    delayL_[writeIdx_] = inL;
    delayR_[writeIdx_] = inR;
    writeIdx_ = (writeIdx_ + 1) % delayLen_;

    x[i * 2] = clampf(delayedL * smooth_, -0.999f, 0.999f);
    x[i * 2 + 1] = clampf(delayedR * smooth_, -0.999f, 0.999f);
  }
}

// ---------------------------------------------------------------------------
// EngineCore
// ---------------------------------------------------------------------------

EngineCore::EngineCore(int sampleRate) : sampleRate_(sampleRate > 0 ? sampleRate : 48000) {
  attackFrames_ = std::max(8, sampleRate_ / 2000);        // 0.5 ms de-click ramp-in
  chokeFrames_ = std::max(32, sampleRate_ * 45 / 10000);  // 4.5 ms choke fade
  stopFadeFrames_ = std::max(64, sampleRate_ * 8 / 1000); // 8 ms transport stop fade
  endFadeFrames_ = std::max(16, sampleRate_ / 375);       // 2.7 ms end-of-sample fade
  oneShotReleaseFrames_ = std::max(1, sampleRate_ * 20 / 1000);    // 20 ms one-shot release
  defaultBassReleaseFrames_ = std::max(1, sampleRate_ * 25 / 1000); // 25 ms default 808 note-off
  glideFrames_ = std::max(1, sampleRate_ * 35 / 1000);             // ~35 ms 808 slide glide
  framesPerTick_ = static_cast<double>(sampleRate_) * 60.0 / (140.0 * 96.0);
  for (int i = 0; i < kMaxSounds; ++i) sounds_[i].store(nullptr, std::memory_order_relaxed);
  for (int r = 0; r < kMaxRows; ++r) {
    levels_[r].store(0.0f, std::memory_order_relaxed);
    blockLevels_[r] = 0.0f;
    repeatPrev_[r] = false;
    repeatFreeTick_[r] = 0.0;
  }
  snapshot_.store(new EngineSnapshot(), std::memory_order_release);
  limiter_.prepare(sampleRate_);
}

EngineCore::~EngineCore() {
  {
    std::lock_guard<std::mutex> lk(retireMutex_);
    retiredSounds_.clear();
  }
  {
    std::lock_guard<std::mutex> lk(snapshotMutex_);
    const EngineSnapshot* live = snapshot_.exchange(nullptr, std::memory_order_acq_rel);
    if (live != nullptr) retiredSnapshots_.push_back(live);
    for (const EngineSnapshot* p : retiredSnapshots_) delete p;
    retiredSnapshots_.clear();
  }
}

int EngineCore::createSound() {
  for (int i = 0; i < kMaxSounds; ++i) {
    if (sounds_[i].load(std::memory_order_relaxed) == nullptr) return i;
  }
  return -1;
}

void EngineCore::loadSound(int id, const float* monoPcm, int frames, int sourceRate, int chokeGroup) {
  if (id < 0 || id >= kMaxSounds || monoPcm == nullptr || frames < 2 || sourceRate <= 0) return;
  auto sound = std::make_unique<Sound>();
  sound->chokeGroup = chokeGroup;

  if (sourceRate == sampleRate_) {
    sound->pcm.assign(monoPcm, monoPcm + frames);
  } else {
    const double ratio = static_cast<double>(sourceRate) / static_cast<double>(sampleRate_);
    const int outFrames = std::max(1, static_cast<int>(std::floor((frames - 1) / ratio)));
    sound->pcm.resize(outFrames);
    for (int i = 0; i < outFrames; ++i) {
      const double srcPos = i * ratio;
      const int i0 = static_cast<int>(srcPos);
      const int i1 = std::min(i0 + 1, frames - 1);
      const float frac = static_cast<float>(srcPos - i0);
      sound->pcm[i] = monoPcm[i0] + (monoPcm[i1] - monoPcm[i0]) * frac;
    }
  }

  // Remove DC so long samples cannot waste headroom.
  double sum = 0.0;
  for (float s : sound->pcm) sum += s;
  const float dc = static_cast<float>(sum / static_cast<double>(sound->pcm.size()));
  if (std::fabs(dc) > 1e-5f) {
    for (float& s : sound->pcm) s -= dc;
  }

  const Sound* old = sounds_[id].exchange(sound.release(), std::memory_order_acq_rel);
  if (old != nullptr) {
    std::lock_guard<std::mutex> lk(retireMutex_);
    retiredSounds_.emplace_back(const_cast<Sound*>(old));
  }
}

void EngineCore::setRowSound(int row, int soundId, int chokeGroup) {
  if (row < 0 || row >= kMaxRows) return;
  rows_[row].soundId.store(soundId, std::memory_order_release);
  rows_[row].chokeGroup.store(chokeGroup, std::memory_order_release);
}

void EngineCore::setRowGain(int row, float gain) {
  if (row < 0 || row >= kMaxRows) return;
  rows_[row].gain.store(clampf(gain, 0.0f, 2.0f), std::memory_order_release);
}

void EngineCore::setRowPan(int row, float pan) {
  if (row < 0 || row >= kMaxRows) return;
  rows_[row].pan.store(clampf(pan, -1.0f, 1.0f), std::memory_order_release);
}

void EngineCore::setRowMute(int row, bool mute) {
  if (row < 0 || row >= kMaxRows) return;
  rows_[row].mute.store(mute, std::memory_order_release);
}

void EngineCore::setRowParams(int row, int semitone, int trimMs, int attackMs, int releaseMs,
                              int cutoffHz, float drive, bool reverse) {
  if (row < 0 || row >= kMaxRows) return;
  rows_[row].semitone.store(clampi(semitone, -24, 24), std::memory_order_release);
  rows_[row].trimMs.store(clampi(trimMs, 0, 10000), std::memory_order_release);
  rows_[row].attackMs.store(clampi(attackMs, 0, 2000), std::memory_order_release);
  rows_[row].releaseMs.store(clampi(releaseMs, 0, 5000), std::memory_order_release);
  rows_[row].cutoffHz.store(clampi(cutoffHz, 0, 20000), std::memory_order_release);
  rows_[row].drive.store(clampf(drive, 0.0f, 1.0f), std::memory_order_release);
  rows_[row].reverse.store(reverse, std::memory_order_release);
}

void EngineCore::setRowRepeat(int row, bool active) {
  if (row < 0 || row >= kMaxRows) return;
  rows_[row].repeat.store(active, std::memory_order_release);
}

void EngineCore::setPattern(int index, const float* velocity, const int* semis, const int* nudges,
                            const int* notes, int notesLen) {
  if (index < 0 || index >= kPatternSlots || velocity == nullptr) return;

  std::lock_guard<std::mutex> lk(snapshotMutex_);
  const EngineSnapshot* cur = snapshot_.load(std::memory_order_acquire);
  EngineSnapshot* next = new EngineSnapshot();
  if (cur != nullptr) *next = *cur;
  Pattern& p = next->patterns[index];
  p.count = 0;
  p.noteCount = 0;

  for (int r = 0; r < kMaxRows; ++r) {
    for (int s = 0; s < kSteps; ++s) {
      const int idx = r * kSteps + s;
      const float v = velocity[idx];
      if (v <= 0.0f) continue;
      const int nudge = nudges ? clampi(nudges[idx], -12, 12) : 0;
      double tick = static_cast<double>(s * kTicksPerStep + nudge);
      tick = std::max(0.0, std::min(static_cast<double>(kLoopTicks - 1), tick));
      RowEvent& ev = p.events[p.count++];
      ev.row = r;
      ev.step = s;
      ev.tick = tick;
      ev.velocity = clampf(v, 0.05f, 1.5f);
      ev.semis = semis ? clampi(semis[idx], -24, 24) : 0;
    }
  }

  // Piano-roll notes: flat 6-int records
  // (startTick, lengthTicks, semis, slide, velocityMilli, row).
  if (notes != nullptr && notesLen >= 6 && (notesLen % 6) == 0) {
    const int maxNotes = std::min(notesLen / 6, kMaxNotes);
    for (int i = 0; i < maxNotes; ++i) {
      const int* rec = notes + i * 6;
      const int velMilli = clampi(rec[4], 0, 2000);
      if (velMilli <= 0) continue;
      const int startTick = clampi(rec[0], 0, kLoopTicks - 1);
      const int lengthTicks = clampi(rec[1], 1, kLoopTicks - startTick);
      PatternNote& n = p.notes[p.noteCount++];
      n.startTick = startTick;
      n.lengthTicks = lengthTicks;
      n.semis = clampi(rec[2], -48, 48);
      n.slide = rec[3] != 0 ? 1 : 0;
      n.velocity = clampf(static_cast<float>(velMilli) / 1000.0f, 0.0f, 2.0f);
      n.row = clampi(rec[5], 0, kMaxRows - 1);
    }
  }

  const EngineSnapshot* old = snapshot_.exchange(next, std::memory_order_acq_rel);
  if (old != nullptr) retiredSnapshots_.push_back(old);
}

void EngineCore::setSong(const int* order, int orderLen, bool songMode, int activePattern) {
  std::lock_guard<std::mutex> lk(snapshotMutex_);
  const EngineSnapshot* cur = snapshot_.load(std::memory_order_acquire);
  EngineSnapshot* next = new EngineSnapshot();
  if (cur != nullptr) *next = *cur;

  next->songLen = 0;
  for (int i = 0; i < kMaxSongBars; ++i) next->songOrder[i] = -1;
  if (order != nullptr && orderLen > 0) {
    const int n = std::min(orderLen, kMaxSongBars);
    for (int i = 0; i < n; ++i) {
      const int idx = order[i];
      next->songOrder[i] = (idx < 0 || idx >= kPatternSlots) ? -1 : idx;
    }
    next->songLen = n;
  }
  next->songMode = songMode;
  next->activePattern = clampi(activePattern, 0, kPatternSlots - 1);

  const EngineSnapshot* old = snapshot_.exchange(next, std::memory_order_acq_rel);
  if (old != nullptr) retiredSnapshots_.push_back(old);
}

void EngineCore::setTempo(float bpm) {
  tempo_.store(clampf(bpm, 30.0f, 300.0f), std::memory_order_release);
}

void EngineCore::setSwing(float percent) {
  swing_.store(clampf(percent, 50.0f, 75.0f), std::memory_order_release);
}

void EngineCore::requestPlay(bool play) {
  playRequest_.store(play, std::memory_order_release);
}

void EngineCore::enqueueLiveRow(int row, float velocity, int64_t inputTimeNs, int semis) {
  if (row < 0 || row >= kMaxRows) return;
  const uint32_t head = triggerHead_.load(std::memory_order_relaxed);
  const uint32_t tail = triggerTail_.load(std::memory_order_acquire);
  if (head - tail >= kTriggerQueueSize) return; // queue full: drop, never block audio
  TriggerMsg& m = triggerQueue_[head % kTriggerQueueSize];
  m.kind = 0;
  m.index = row;
  m.velocity = velocity;
  m.semis = semis;
  m.chokeGroup = 0;
  m.inputNs = inputTimeNs;
  triggerHead_.store(head + 1, std::memory_order_release);
}

void EngineCore::enqueuePreviewSound(int soundId, float velocity, int chokeGroup, int64_t inputTimeNs) {
  if (soundId < 0 || soundId >= kMaxSounds) return;
  const uint32_t head = triggerHead_.load(std::memory_order_relaxed);
  const uint32_t tail = triggerTail_.load(std::memory_order_acquire);
  if (head - tail >= kTriggerQueueSize) return;
  TriggerMsg& m = triggerQueue_[head % kTriggerQueueSize];
  m.kind = 1;
  m.index = soundId;
  m.velocity = velocity;
  m.semis = 0;
  m.chokeGroup = chokeGroup;
  m.inputNs = inputTimeNs;
  triggerHead_.store(head + 1, std::memory_order_release);
}

int EngineCore::drainTrace(TraceEntry* out, int maxEntries) {
  if (out == nullptr || maxEntries <= 0) return 0;
  const uint32_t head = traceHead_.load(std::memory_order_acquire);
  uint32_t tail = traceTail_.load(std::memory_order_relaxed);
  int n = 0;
  while (tail != head && n < maxEntries) {
    out[n++] = traceQueue_[tail % kTraceQueueSize];
    tail++;
  }
  traceTail_.store(tail, std::memory_order_release);
  return n;
}

void EngineCore::pushTrace(int64_t inputNs, int64_t renderNs, int offsetFrames, int row) {
  const uint32_t head = traceHead_.load(std::memory_order_relaxed);
  const uint32_t tail = traceTail_.load(std::memory_order_acquire);
  if (head - tail >= kTraceQueueSize) return;
  TraceEntry& e = traceQueue_[head % kTraceQueueSize];
  e.inputNs = inputNs;
  e.renderNs = renderNs;
  e.blockOffsetFrames = offsetFrames;
  e.row = row;
  traceHead_.store(head + 1, std::memory_order_release);
}

void EngineCore::getLevels(float* out) const {
  if (out == nullptr) return;
  for (int r = 0; r < kMaxRows; ++r) out[r] = levels_[r].load(std::memory_order_relaxed);
}

double EngineCore::tickAt(int64_t frame) const {
  return anchorTick_ + static_cast<double>(frame - anchorFrame_) / framesPerTick_;
}

EngineCore::RowRuntime EngineCore::readRow(int row) const {
  RowRuntime rt;
  rt.semitone = rows_[row].semitone.load(std::memory_order_relaxed);
  rt.trimMs = rows_[row].trimMs.load(std::memory_order_relaxed);
  rt.attackMs = rows_[row].attackMs.load(std::memory_order_relaxed);
  rt.releaseMs = rows_[row].releaseMs.load(std::memory_order_relaxed);
  rt.cutoffHz = rows_[row].cutoffHz.load(std::memory_order_relaxed);
  rt.drive = rows_[row].drive.load(std::memory_order_relaxed);
  rt.reverse = rows_[row].reverse.load(std::memory_order_relaxed);
  rt.pan = rows_[row].pan.load(std::memory_order_relaxed);
  return rt;
}

const Sound* EngineCore::soundFor(int soundId) const {
  if (soundId < 0 || soundId >= kMaxSounds) return nullptr;
  return sounds_[soundId].load(std::memory_order_acquire);
}

void EngineCore::startFade(Voice& v, int frames) {
  if (v.state == 0) return;
  const float step = 1.0f / static_cast<float>(std::max(1, frames));
  if (v.state != 2) {
    v.state = 2;
    v.fadeMul = 1.0f;
    v.fadeStep = step;
  } else {
    v.fadeStep = std::max(v.fadeStep, step);
  }
}

EngineCore::Voice* EngineCore::pickVoice(Voice* voices) {
  for (int i = 0; i < kMaxVoices; ++i) {
    if (voices[i].state == 0) return &voices[i];
  }
  Voice* oldest = &voices[0];
  for (int i = 1; i < kMaxVoices; ++i) {
    if (voices[i].age < oldest->age) oldest = &voices[i];
  }
  return oldest;
}

void EngineCore::configureVoice(Voice& v, const Sound* sound, float velocity, double totalSemis,
                                const RowRuntime& rt, int row) {
  const int len = static_cast<int>(sound->pcm.size());
  v.sound = sound;
  int trimFrames = rt.trimMs * sampleRate_ / 1000;
  if (trimFrames < 0) trimFrames = 0;
  if (trimFrames > len - 2) trimFrames = len - 2;
  const double ratio = std::pow(2.0, totalSemis / 12.0);
  v.reverse = rt.reverse;
  v.inc = rt.reverse ? -ratio : ratio;
  v.incTarget = v.inc;
  v.glideLeft = 0;
  v.pos = rt.reverse ? static_cast<double>(len - 1 - trimFrames) : static_cast<double>(trimFrames);
  v.gain = clampf(velocity, 0.0f, 2.0f) * kMasterGain;
  // Linear pan law: center is 1.0 on both channels.
  v.panL = 1.0f - std::max(0.0f, rt.pan);
  v.panR = 1.0f + std::min(0.0f, rt.pan);
  const int attackFrames =
      rt.attackMs > 0 ? std::max(1, rt.attackMs * sampleRate_ / 1000) : attackFrames_;
  v.attackLeft = attackFrames;
  v.attackStep = 1.0f / static_cast<float>(attackFrames);
  v.env = 0.0f;
  v.fadeMul = 1.0f;
  v.fadeStep = 0.0f;
  v.chokeGroup = 0;
  v.age = 0;
  v.row = row;
  v.drive = clampf(rt.drive, 0.0f, 1.0f);
  if (rt.cutoffHz > 0) {
    const float fc = clampf(static_cast<float>(rt.cutoffHz), 10.0f,
                            static_cast<float>(sampleRate_) * 0.45f);
    v.cutoffCoef = 1.0f - std::exp(-2.0f * kPiF * fc / static_cast<float>(sampleRate_));
  } else {
    v.cutoffCoef = 0.0f;
  }
  v.lp1 = 0.0f;
  v.lp2 = 0.0f;
  v.state = 1;
  v.releaseLeft = -1;
  v.releaseFadeFrames = 1;
  v.bass = false;
  v.loopWhileGated = false;
  v.gateHeld = false;
  v.gateKey = 0;
}

void EngineCore::startOneShot(Voice* voices, int row, float velocity, int semis, bool live,
                              int traceOffsetFrames, int64_t traceInputNs) {
  if (row < 0 || row >= kMaxRows) return;
  if (!live && rows_[row].mute.load(std::memory_order_relaxed)) return;
  const int soundId = rows_[row].soundId.load(std::memory_order_acquire);
  const Sound* sound = soundFor(soundId);
  if (sound == nullptr || sound->pcm.size() < 2) return;

  const RowRuntime rt = readRow(row);
  const float gain = rows_[row].gain.load(std::memory_order_relaxed);
  const int group = rows_[row].chokeGroup.load(std::memory_order_relaxed);

  if (group != 0) {
    for (int i = 0; i < kMaxVoices; ++i) {
      Voice& o = voices[i];
      if ((o.state == 1 || o.state == 2) && o.chokeGroup == group) {
        startFade(o, chokeFrames_);
      }
    }
  }

  Voice* v = pickVoice(voices);
  *v = Voice{};
  configureVoice(*v, sound, velocity * gain, static_cast<double>(semis) + rt.semitone, rt, row);
  v->chokeGroup = group;
  v->age = ++ageCounter_;
  if (rt.releaseMs > 0) {
    v->releaseLeft = std::max(1, rt.releaseMs * sampleRate_ / 1000);
    v->releaseFadeFrames = oneShotReleaseFrames_;
  }

  if (live && traceInputNs > 0) {
    pushTrace(traceInputNs, nowMonotonicNs(), traceOffsetFrames, row);
  }
}

void EngineCore::startPreview(Voice* voices, const Sound* sound, float velocity, int chokeGroup,
                              int64_t traceInputNs) {
  if (sound == nullptr || sound->pcm.size() < 2) return;
  if (chokeGroup != 0) {
    for (int i = 0; i < kMaxVoices; ++i) {
      Voice& o = voices[i];
      if ((o.state == 1 || o.state == 2) && o.chokeGroup == chokeGroup) {
        startFade(o, chokeFrames_);
      }
    }
  }
  Voice* v = pickVoice(voices);
  *v = Voice{};
  RowRuntime defaults; // no row parameters for a raw sound preview
  configureVoice(*v, sound, velocity, 0.0, defaults, -1);
  v->chokeGroup = chokeGroup;
  v->age = ++ageCounter_;
  if (traceInputNs > 0) {
    pushTrace(traceInputNs, nowMonotonicNs(), 0, -1);
  }
}

void EngineCore::triggerBassNoteOn(Voice* voices, int row, float velocity, int semis, bool slide,
                                   uint64_t gateKey) {
  if (row < 0 || row >= kMaxRows) return;
  if (rows_[row].mute.load(std::memory_order_relaxed)) return;
  const int soundId = rows_[row].soundId.load(std::memory_order_acquire);
  const Sound* sound = soundFor(soundId);
  if (sound == nullptr || sound->pcm.size() < 2) return;

  const RowRuntime rt = readRow(row);
  const double totalSemis = static_cast<double>(semis) + static_cast<double>(rt.semitone);
  const double ratio = std::pow(2.0, totalSemis / 12.0);

  // Monophonic 808: look for a voice currently holding a gated 808 note.
  Voice* active = nullptr;
  for (int i = 0; i < kMaxVoices; ++i) {
    Voice& o = voices[i];
    if (o.state == 1 && o.bass && o.gateHeld) {
      active = &o;
      break;
    }
  }

  if (slide && active != nullptr) {
    // Slide: retarget the sounding voice with a ~35 ms glide and keep it
    // running (no new attack, no retrigger).
    active->incTarget = active->reverse ? -ratio : ratio;
    active->glideLeft = glideFrames_;
    active->gateKey = gateKey;
    return;
  }

  // Non-slide retrigger replaces the old 808 with a quick de-click fade.
  if (active != nullptr) startFade(*active, chokeFrames_);

  const int group = rows_[row].chokeGroup.load(std::memory_order_relaxed);
  if (group != 0) {
    for (int i = 0; i < kMaxVoices; ++i) {
      Voice& o = voices[i];
      if ((o.state == 1 || o.state == 2) && o.chokeGroup == group && &o != active) {
        startFade(o, chokeFrames_);
      }
    }
  }

  const float gain = rows_[row].gain.load(std::memory_order_relaxed);
  Voice* v = pickVoice(voices);
  *v = Voice{};
  configureVoice(*v, sound, velocity * gain, totalSemis, rt, row);
  v->chokeGroup = group;
  v->age = ++ageCounter_;
  v->bass = true;
  v->loopWhileGated = true; // a gated 808 sustains by looping until note-off
  v->gateHeld = true;
  v->gateKey = gateKey;
  v->releaseLeft = -1;
}

void EngineCore::triggerBassNoteOff(Voice* voices, uint64_t gateKey) {
  for (int i = 0; i < kMaxVoices; ++i) {
    Voice& o = voices[i];
    if (o.state == 1 && o.bass && o.gateHeld && o.gateKey == gateKey) {
      const RowRuntime rt = readRow(o.row >= 0 ? o.row : kBassRow);
      int frames = rt.releaseMs > 0 ? rt.releaseMs * sampleRate_ / 1000 : defaultBassReleaseFrames_;
      if (frames < 1) frames = 1;
      startFade(o, frames);
      o.gateHeld = false;
    }
  }
}

void EngineCore::dispatchEvent(Voice* voices, int kind, int row, float velocity, int semis,
                               int slide, uint64_t gateKey) {
  if (kind == 0) {
    startOneShot(voices, row, velocity, semis, false, 0, 0);
  } else if (kind == 1) {
    triggerBassNoteOff(voices, gateKey);
  } else {
    triggerBassNoteOn(voices, kBassRow, velocity, semis, slide != 0, gateKey);
  }
}

void EngineCore::drainLiveTriggers(Voice* voices) {
  uint32_t tail = triggerTail_.load(std::memory_order_relaxed);
  const uint32_t head = triggerHead_.load(std::memory_order_acquire);
  while (tail != head) {
    const TriggerMsg& m = triggerQueue_[tail % kTriggerQueueSize];
    if (m.kind == 0) {
      // Live row triggers ignore mute but honour gain/pan/row params.
      startOneShot(voices, m.index, m.velocity, m.semis, true, 0, m.inputNs);
    } else {
      const Sound* sound = soundFor(m.index);
      startPreview(voices, sound, m.velocity, m.chokeGroup, m.inputNs);
    }
    tail++;
  }
  triggerTail_.store(tail, std::memory_order_release);
}

void EngineCore::renderVoices(Voice* voices, float* out, int frames) {
  for (int i = 0; i < kMaxVoices; ++i) {
    Voice& v = voices[i];
    if (v.state == 0) continue;
    const Sound* snd = v.sound;
    if (snd == nullptr) {
      v.state = 0;
      continue;
    }
    const int len = static_cast<int>(snd->pcm.size());
    const float* pcm = snd->pcm.data();
    double pos = v.pos;
    double inc = v.inc;
    const double incTarget = v.incTarget;
    int glideLeft = v.glideLeft;
    float env = v.env;
    int attackLeft = v.attackLeft;
    const float attackStep = v.attackStep;
    float fadeMul = v.fadeMul;
    float fs = v.fadeStep;
    int state = v.state;
    const float gainL = v.gain * v.panL;
    const float gainR = v.gain * v.panR;
    const float drive = v.drive;
    const float cutoffCoef = v.cutoffCoef;
    float lp1 = v.lp1;
    float lp2 = v.lp2;
    const bool reverse = v.reverse;
    const bool sustained = v.loopWhileGated && v.gateHeld;
    const int releaseFadeFrames = v.releaseFadeFrames;
    int releaseLeft = v.releaseLeft;
    const float drivePre = 1.0f + 7.0f * drive;
    const float drivePost = 1.0f / (1.0f + 2.5f * drive);
    const int row = v.row;
    const double wrapSpan = static_cast<double>(len - 1);
    float* levels = levelsTarget_;

    int n = 0;
    for (; n < frames; ++n) {
      if (state == 2) {
        fadeMul -= fs;
        if (fadeMul <= 0.0f) {
          state = 0;
          break;
        }
      }
      if (reverse) {
        if (pos <= 0.0) {
          if (sustained) {
            pos += wrapSpan;
          } else {
            state = 0;
            break;
          }
        }
      } else {
        if (pos >= wrapSpan) {
          if (sustained) {
            pos -= wrapSpan;
          } else {
            state = 0;
            break;
          }
        }
      }
      // One-shot timed release (row releaseMs): begin a ~20 ms fade after the delay.
      if (releaseLeft > 0) {
        releaseLeft--;
        if (releaseLeft == 0 && state == 1) {
          state = 2;
          fadeMul = 1.0f;
          fs = 1.0f / static_cast<float>(releaseFadeFrames);
        }
      }
      const float envOut = env;
      if (attackLeft > 0) {
        env += attackStep;
        attackLeft--;
        if (attackLeft == 0) env = 1.0f;
      }
      int i0 = static_cast<int>(pos);
      if (i0 < 0) i0 = 0;
      if (i0 > len - 2) i0 = len - 2;
      const float frac = static_cast<float>(pos - static_cast<double>(i0));
      const float s = pcm[i0] + (pcm[i0 + 1] - pcm[i0]) * frac;
      float m = envOut * fadeMul;
      if (!sustained) {
        if (reverse) {
          if (i0 < endFadeFrames_) m *= static_cast<float>(i0) / static_cast<float>(endFadeFrames_);
        } else {
          const int remaining = len - 1 - i0;
          if (remaining < endFadeFrames_) {
            m *= static_cast<float>(remaining) / static_cast<float>(endFadeFrames_);
          }
        }
      }
      float s2 = s * m;
      if (cutoffCoef > 0.0f) {
        // Per-voice 2-pole low-pass: two cascaded one-pole sections.
        lp1 += cutoffCoef * (s2 - lp1);
        lp2 += cutoffCoef * (lp1 - lp2);
        s2 = lp2;
      }
      if (drive > 0.0f) {
        s2 = std::tanh(s2 * drivePre) * drivePost;
      }
      const float outL = s2 * gainL;
      const float outR = s2 * gainR;
      out[n * 2] += outL;
      out[n * 2 + 1] += outR;
      if (levels != nullptr && row >= 0 && row < kMaxRows) {
        const float c = std::max(std::fabs(outL), std::fabs(outR));
        if (c > levels[row]) levels[row] = c;
      }
      if (glideLeft > 0) {
        inc += (incTarget - inc) / static_cast<double>(glideLeft);
        glideLeft--;
        if (glideLeft == 0) inc = incTarget;
      }
      pos += inc;
    }
    v.pos = pos;
    v.inc = inc;
    v.glideLeft = glideLeft;
    v.env = env;
    v.attackLeft = attackLeft;
    v.fadeMul = fadeMul;
    v.fadeStep = fs;
    v.state = state;
    v.lp1 = lp1;
    v.lp2 = lp2;
    v.releaseLeft = releaseLeft;
    if (state == 0) {
      v.sound = nullptr;
      v.gateHeld = false;
    }
  }
}

void EngineCore::renderBlock(float* out, int frames) {
  if (out == nullptr || frames <= 0) return;
  const int64_t f0 = frame_;

  // Tempo changes re-anchor the frame/tick mapping at the start of this block.
  const double bpm = static_cast<double>(tempo_.load(std::memory_order_relaxed));
  if (std::fabs(bpm - bpmAudio_) > 1e-9) {
    const double tNow = tickAt(f0);
    anchorTick_ = tNow;
    anchorFrame_ = f0;
    bpmAudio_ = bpm;
    framesPerTick_ = static_cast<double>(sampleRate_) * 60.0 / (bpm * 96.0);
  }

  const bool wantPlay = playRequest_.load(std::memory_order_acquire);
  bool justStopped = false;
  if (wantPlay && !playingAudio_) {
    playingAudio_ = true;
    anchorTick_ = 0.0;
    anchorFrame_ = f0;
    framesPerTick_ = static_cast<double>(sampleRate_) * 60.0 / (bpmAudio_ * 96.0);
  } else if (!wantPlay && playingAudio_) {
    playingAudio_ = false;
    justStopped = true;
    for (Voice& v : voices_) {
      if (v.state == 1 || v.state == 2) startFade(v, stopFadeFrames_);
    }
    posStep_.store(-1, std::memory_order_release);
    posBar_.store(-1, std::memory_order_release);
  }

  std::memset(out, 0, sizeof(float) * 2 * static_cast<size_t>(frames));
  for (int r = 0; r < kMaxRows; ++r) blockLevels_[r] = 0.0f;
  levelsTarget_ = blockLevels_;

  // Live input is always applied at the first frame of the block.
  drainLiveTriggers(voices_);

  bool repeatOn[kMaxRows];
  for (int r = 0; r < kMaxRows; ++r) repeatOn[r] = rows_[r].repeat.load(std::memory_order_relaxed);

  ScheduledEvent sched[kMaxSchedEvents];
  int nSched = 0;

  if (playingAudio_) {
    const double swing = static_cast<double>(swing_.load(std::memory_order_relaxed));
    const double swingTicks = (swing - 50.0) / 100.0 * 2.0 * kTicksPerStep;
    const double t0 = tickAt(f0);
    const double t1 = tickAt(f0 + frames);
    const EngineSnapshot* snap = snapshot_.load(std::memory_order_acquire);
    const bool songActive = snap != nullptr && snap->songMode && snap->songLen > 0;

    if (t1 > t0) {
      long long k0 = static_cast<long long>(std::floor(t0 / static_cast<double>(kLoopTicks)));
      long long k1 = static_cast<long long>(std::floor((t1 - 1e-9) / static_cast<double>(kLoopTicks)));
      // Start one bar early so a note-off landing exactly on the bar boundary
      // (tick 384 of the previous bar) is not missed.
      long long startBar = k0 - 1;
      if (startBar < 0) startBar = 0;
      if (k1 < startBar) k1 = startBar;
      // Guard against absurdly large blocks: bound the number of bars scanned.
      const long long maxBars = (k1 - startBar > 4) ? 4 : (k1 - startBar);

      for (long long bi = 0; bi <= maxBars; ++bi) {
        const long long k = startBar + bi;
        const Pattern* pat = nullptr;
        if (snap != nullptr) {
          if (songActive) {
            const int idx = snap->songOrder[k % snap->songLen];
            if (idx >= 0 && idx < kPatternSlots) pat = &snap->patterns[idx];
          } else {
            pat = &snap->patterns[snap->activePattern];
          }
        }
        const double base = static_cast<double>(k) * kLoopTicks;
        uint16_t hitMask[kSteps];
        for (int s = 0; s < kSteps; ++s) hitMask[s] = 0;

        if (pat != nullptr) {
          for (int e = 0; e < pat->count; ++e) {
            const RowEvent& ev = pat->events[e];
            const double evTick = base + ev.tick + ((ev.step & 1) ? swingTicks : 0.0);
            const long long evFrame =
                anchorFrame_ + static_cast<long long>(std::llround((evTick - anchorTick_) * framesPerTick_));
            if (evFrame >= f0 && evFrame < f0 + frames) {
              if (nSched < kMaxSchedEvents) {
                ScheduledEvent& se = sched[nSched++];
                se.offset = static_cast<int>(evFrame - f0);
                se.kind = 0;
                se.row = ev.row;
                se.velocity = ev.velocity;
                se.semis = ev.semis;
                se.slide = 0;
                se.gateKey = 0;
              }
              if (ev.tick == static_cast<double>(ev.step * kTicksPerStep) &&
                  ((ev.step & 1) == 0 || std::fabs(swingTicks) < 1e-9)) {
                hitMask[ev.step] |= static_cast<uint16_t>(1u << ev.row);
              }
            }
          }
          // Piano-roll notes: bass row keeps gated 808 note-on/off semantics;
          // every other row fires a one-shot at the note-on frame and ignores
          // length and slide (no note-off).
          for (int ni = 0; ni < pat->noteCount; ++ni) {
            const PatternNote& note = pat->notes[ni];
            const int noteRow = (note.row >= 0 && note.row < kMaxRows) ? note.row : kBassRow;
            const double onTick = base + note.startTick;
            const long long onFrame =
                anchorFrame_ + static_cast<long long>(std::llround((onTick - anchorTick_) * framesPerTick_));
            if (noteRow != kBassRow) {
              if (onFrame >= f0 && onFrame < f0 + frames && nSched < kMaxSchedEvents) {
                ScheduledEvent& se = sched[nSched++];
                se.offset = static_cast<int>(onFrame - f0);
                se.kind = 0; // same one-shot trigger path as a pattern hit
                se.row = noteRow;
                se.velocity = note.velocity;
                se.semis = note.semis;
                se.slide = 0;
                se.gateKey = 0;
              }
              continue;
            }
            const uint64_t key = static_cast<uint64_t>(k) * 64u + static_cast<uint64_t>(ni) + 1u;
            const double offTick = base + note.startTick + note.lengthTicks;
            const long long offFrame =
                anchorFrame_ + static_cast<long long>(std::llround((offTick - anchorTick_) * framesPerTick_));
            if (onFrame >= f0 && onFrame < f0 + frames && nSched < kMaxSchedEvents) {
              ScheduledEvent& se = sched[nSched++];
              se.offset = static_cast<int>(onFrame - f0);
              se.kind = 2;
              se.row = kBassRow;
              se.velocity = note.velocity;
              se.semis = note.semis;
              se.slide = note.slide;
              se.gateKey = key;
            }
            if (offFrame >= f0 && offFrame < f0 + frames && nSched < kMaxSchedEvents) {
              ScheduledEvent& se = sched[nSched++];
              se.offset = static_cast<int>(offFrame - f0);
              se.kind = 1;
              se.row = kBassRow;
              se.velocity = 0.0f;
              se.semis = 0;
              se.slide = 0;
              se.gateKey = key;
            }
          }
        }

        // Note repeat: every unswung 24-tick grid boundary inside this bar.
        for (int s = 0; s < kSteps; ++s) {
          const double gridTick = base + s * kTicksPerStep;
          const long long gridFrame =
              anchorFrame_ + static_cast<long long>(std::llround((gridTick - anchorTick_) * framesPerTick_));
          if (gridFrame < f0 || gridFrame >= f0 + frames) continue;
          for (int r = 0; r < kMaxRows; ++r) {
            if (!repeatOn[r]) continue;
            if (hitMask[s] & static_cast<uint16_t>(1u << r)) continue;
            if (nSched >= kMaxSchedEvents) break;
            ScheduledEvent& se = sched[nSched++];
            se.offset = static_cast<int>(gridFrame - f0);
            se.kind = 0;
            se.row = r;
            se.velocity = 1.0f;
            se.semis = 0;
            se.slide = 0;
            se.gateKey = 0;
          }
        }
      }
    }

    // Transport position for the UI (accounting for the live snapshot).
    const double tickNow = tickAt(f0 + frames);
    const double loopTicks =
        songActive ? static_cast<double>(snap->songLen) * kLoopTicks : static_cast<double>(kLoopTicks);
    double intoLoop = std::fmod(tickNow, loopTicks);
    if (intoLoop < 0.0) intoLoop += loopTicks;
    int step = static_cast<int>(intoLoop / kTicksPerStep) % kSteps;
    if (step < 0) step = 0;
    int bar = 0;
    if (songActive) {
      bar = static_cast<int>(intoLoop / kLoopTicks);
      if (bar < 0) bar = 0;
      if (bar >= snap->songLen) bar = snap->songLen - 1;
    }
    posStep_.store(step, std::memory_order_release);
    posBar_.store(bar, std::memory_order_release);
  } else {
    // Stopped: enabled repeat rows free-run a 24-tick grid anchored when the
    // flag turns on (or when the transport stops).
    for (int r = 0; r < kMaxRows; ++r) {
      if (!repeatOn[r]) continue;
      if (!repeatPrev_[r] || justStopped) repeatFreeTick_[r] = 0.0;
      const double tStart = repeatFreeTick_[r];
      const double tEnd = tStart + static_cast<double>(frames) / framesPerTick_;
      long long m = static_cast<long long>(std::ceil((tStart - 1e-9) / static_cast<double>(kTicksPerStep)));
      for (;; ++m) {
        const double tick = static_cast<double>(m) * kTicksPerStep;
        if (tick >= tEnd - 1e-9) break;
        const long long off = static_cast<long long>(std::llround((tick - tStart) * framesPerTick_));
        if (off >= 0 && off < frames && nSched < kMaxSchedEvents) {
          ScheduledEvent& se = sched[nSched++];
          se.offset = static_cast<int>(off);
          se.kind = 0;
          se.row = r;
          se.velocity = 1.0f;
          se.semis = 0;
          se.slide = 0;
          se.gateKey = 0;
        }
        if (m > 1000000000LL) break;
      }
      repeatFreeTick_[r] = tEnd;
    }
  }

  for (int r = 0; r < kMaxRows; ++r) repeatPrev_[r] = repeatOn[r];

  // Stable insertion sort by (offset, kind): hits, then note-offs, then note-ons.
  for (int i = 1; i < nSched; ++i) {
    ScheduledEvent key = sched[i];
    int j = i - 1;
    while (j >= 0 && (sched[j].offset > key.offset ||
                      (sched[j].offset == key.offset && sched[j].kind > key.kind))) {
      sched[j + 1] = sched[j];
      j--;
    }
    sched[j + 1] = key;
  }

  int pos = 0;
  for (int i = 0; i < nSched; ++i) {
    const int off = clampi(sched[i].offset, pos, frames);
    if (off > pos) {
      renderVoices(voices_, out + pos * 2, off - pos);
      pos = off;
    }
    dispatchEvent(voices_, sched[i].kind, sched[i].row, sched[i].velocity, sched[i].semis,
                  sched[i].slide, sched[i].gateKey);
  }
  if (pos < frames) renderVoices(voices_, out + pos * 2, frames - pos);

  limiter_.process(out, frames);
  for (int r = 0; r < kMaxRows; ++r) levels_[r].store(blockLevels_[r], std::memory_order_relaxed);
  levelsTarget_ = nullptr;
  frame_ += frames;
}

int EngineCore::renderOffline(float bpm, float swing, int loops, float tailSeconds,
                              std::vector<float>& out) {
  bpm = clampf(bpm, 30.0f, 300.0f);
  swing = clampf(swing, 50.0f, 75.0f);
  loops = clampi(loops, 1, 64);
  tailSeconds = clampf(tailSeconds, 0.0f, 20.0f);

  const EngineSnapshot* snap = snapshot_.load(std::memory_order_acquire);
  const bool songActive = snap != nullptr && snap->songMode && snap->songLen > 0;
  const int loopBars = songActive ? snap->songLen : 1;

  std::vector<Voice> voices(kMaxVoices);
  Limiter lim;
  lim.prepare(sampleRate_);
  levelsTarget_ = nullptr; // offline render must not touch the live meters

  const double fpt = static_cast<double>(sampleRate_) * 60.0 / (static_cast<double>(bpm) * 96.0);
  const double swingTicks = (static_cast<double>(swing) - 50.0) / 100.0 * 2.0 * kTicksPerStep;
  const long long totalBars = static_cast<long long>(loops) * loopBars;
  const double totalTicks = static_cast<double>(totalBars) * kLoopTicks;
  const long long bodyFrames = static_cast<long long>(std::llround(totalTicks * fpt));
  const long long tailFrames = static_cast<long long>(std::llround(static_cast<double>(tailSeconds) * sampleRate_));
  const long long totalFrames = bodyFrames + tailFrames;
  out.assign(static_cast<size_t>(totalFrames) * 2, 0.0f);

  struct OfflineEvent {
    long long frame;
    int kind; // 0 hit, 1 note-off, 2 note-on
    int row;
    float velocity;
    int semis;
    int slide;
    uint64_t gateKey;
  };
  std::vector<OfflineEvent> events;
  if (snap != nullptr) {
    events.reserve(static_cast<size_t>(totalBars) * 200);
    for (long long bar = 0; bar < totalBars; ++bar) {
      const Pattern* pat = nullptr;
      if (songActive) {
        const int idx = snap->songOrder[bar % loopBars];
        if (idx >= 0 && idx < kPatternSlots) pat = &snap->patterns[idx];
      } else {
        pat = &snap->patterns[snap->activePattern];
      }
      if (pat == nullptr) continue;
      const double base = static_cast<double>(bar) * kLoopTicks;
      for (int e = 0; e < pat->count; ++e) {
        const RowEvent& ev = pat->events[e];
        const double tick = base + ev.tick + ((ev.step & 1) ? swingTicks : 0.0);
        const long long f = static_cast<long long>(std::llround(tick * fpt));
        if (f >= 0 && f < bodyFrames) events.push_back({f, 0, ev.row, ev.velocity, ev.semis, 0, 0});
      }
      for (int ni = 0; ni < pat->noteCount; ++ni) {
        const PatternNote& note = pat->notes[ni];
        const int noteRow = (note.row >= 0 && note.row < kMaxRows) ? note.row : kBassRow;
        const long long onF = static_cast<long long>(std::llround((base + note.startTick) * fpt));
        if (noteRow != kBassRow) {
          // Non-bass rows: one-shot at the note-on frame; length/slide ignored.
          if (onF >= 0 && onF < bodyFrames) {
            events.push_back({onF, 0, noteRow, note.velocity, note.semis, 0, 0});
          }
          continue;
        }
        const uint64_t key = static_cast<uint64_t>(bar) * 64u + static_cast<uint64_t>(ni) + 1u;
        const long long offF =
            static_cast<long long>(std::llround((base + note.startTick + note.lengthTicks) * fpt));
        if (onF >= 0 && onF < bodyFrames) {
          events.push_back({onF, 2, kBassRow, note.velocity, note.semis, note.slide, key});
        }
        // Allow a note-off exactly on the loop boundary so the gated 808 is
        // released at the wrap instead of sustaining through the tail.
        if (offF >= 0 && offF < totalFrames) {
          events.push_back({offF, 1, kBassRow, 0.0f, 0, 0, key});
        }
      }
    }
  }
  std::stable_sort(events.begin(), events.end(), [](const OfflineEvent& a, const OfflineEvent& b) {
    if (a.frame != b.frame) return a.frame < b.frame;
    return a.kind < b.kind;
  });

  const int kBlock = 256;
  float buf[kBlock * 2];
  size_t next = 0;
  long long fpos = 0;
  while (fpos < totalFrames) {
    const int n = static_cast<int>(std::min<long long>(kBlock, totalFrames - fpos));
    std::memset(buf, 0, sizeof(float) * 2 * static_cast<size_t>(n));
    int off = 0;
    while (next < events.size() && events[next].frame < fpos + n) {
      const int evOff = static_cast<int>(std::max<long long>(0, events[next].frame - fpos));
      if (evOff > off) {
        renderVoices(voices.data(), buf + off * 2, evOff - off);
        off = evOff;
      }
      dispatchEvent(voices.data(), events[next].kind, events[next].row, events[next].velocity,
                    events[next].semis, events[next].slide, events[next].gateKey);
      next++;
    }
    if (off < n) renderVoices(voices.data(), buf + off * 2, n - off);
    lim.process(buf, n);
    std::memcpy(out.data() + static_cast<size_t>(fpos) * 2, buf, sizeof(float) * 2 * static_cast<size_t>(n));
    fpos += n;
  }

  // Fade the very end of the tail so the file closes cleanly.
  const int fadeN = static_cast<int>(std::min<long long>(totalFrames, sampleRate_ * 60LL / 1000LL));
  for (int i = 0; i < fadeN; ++i) {
    const float g = static_cast<float>(i) / static_cast<float>(fadeN);
    const size_t idx = static_cast<size_t>(totalFrames - fadeN + i) * 2;
    out[idx] *= g;
    out[idx + 1] *= g;
  }
  return static_cast<int>(totalFrames);
}

} // namespace beatbox
