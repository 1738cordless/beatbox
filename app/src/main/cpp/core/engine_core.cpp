#include "core/engine_core.h"

#include <algorithm>
#include <chrono>
#include <cmath>
#include <cstring>

namespace beatbox {
namespace {

constexpr float kMasterGain = 0.9f;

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
  framesPerTick_ = static_cast<double>(sampleRate_) * 60.0 / (140.0 * 96.0);
  for (int i = 0; i < kMaxSounds; ++i) sounds_[i].store(nullptr, std::memory_order_relaxed);
  limiter_.prepare(sampleRate_);
}

EngineCore::~EngineCore() {
  {
    std::lock_guard<std::mutex> lk(retireMutex_);
    retiredSounds_.clear();
  }
  for (const PatternSnapshot* p : retiredPatterns_) delete p;
  retiredPatterns_.clear();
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

void EngineCore::setRowMute(int row, bool mute) {
  if (row < 0 || row >= kMaxRows) return;
  rows_[row].mute.store(mute, std::memory_order_release);
}

void EngineCore::commitPattern(const float* velocity, const int* semis, const int* nudges) {
  if (velocity == nullptr) return;
  auto* snap = new PatternSnapshot();
  for (int r = 0; r < kMaxRows; ++r) {
    for (int s = 0; s < kSteps; ++s) {
      const int idx = r * kSteps + s;
      const float v = velocity[idx];
      if (v <= 0.0f) continue;
      const int nudge = nudges ? clampi(nudges[idx], -12, 12) : 0;
      double tick = static_cast<double>(s * kTicksPerStep + nudge);
      tick = std::max(0.0, std::min(static_cast<double>(kLoopTicks - 1), tick));
      RowEvent& ev = snap->events[snap->count++];
      ev.row = r;
      ev.step = s;
      ev.tick = tick;
      ev.velocity = clampf(v, 0.05f, 1.5f);
      ev.semis = semis ? clampi(semis[idx], -24, 24) : 0;
    }
  }
  const PatternSnapshot* old = pattern_.exchange(snap, std::memory_order_acq_rel);
  if (old != nullptr) retiredPatterns_.push_back(old);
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

double EngineCore::tickAt(int64_t frame) const {
  return anchorTick_ + static_cast<double>(frame - anchorFrame_) / framesPerTick_;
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

void EngineCore::startVoice(Voice* voices, const Sound* sound, float velocity, int chokeGroup,
                            double semis, bool live, int traceRow, int traceOffsetFrames,
                            int64_t traceInputNs) {
  if (sound == nullptr || sound->pcm.size() < 2) return;

  if (chokeGroup != 0) {
    for (int i = 0; i < kMaxVoices; ++i) {
      Voice& v = voices[i];
      if ((v.state == 1 || v.state == 2) && v.chokeGroup == chokeGroup) {
        startFade(v, chokeFrames_);
      }
    }
  }

  Voice* v = pickVoice(voices);
  *v = Voice{};
  v->sound = sound;
  v->pos = 0.0;
  const float ratio = std::pow(2.0f, static_cast<float>(semis) / 12.0f);
  v->inc = static_cast<double>(ratio);
  v->gain = clampf(velocity, 0.0f, 2.0f) * kMasterGain;
  v->panL = 1.0f;
  v->panR = 1.0f;
  v->state = 1;
  v->attackLeft = attackFrames_;
  v->attackStep = 1.0f / static_cast<float>(attackFrames_);
  v->env = 0.0f;
  v->fadeMul = 1.0f;
  v->fadeStep = 0.0f;
  v->chokeGroup = chokeGroup;
  v->age = ++ageCounter_;

  if (live && traceInputNs > 0) {
    pushTrace(traceInputNs, nowMonotonicNs(), traceOffsetFrames, traceRow);
  }
}

void EngineCore::drainLiveTriggers(Voice* voices, int /*frames*/) {
  uint32_t tail = triggerTail_.load(std::memory_order_relaxed);
  const uint32_t head = triggerHead_.load(std::memory_order_acquire);
  while (tail != head) {
    const TriggerMsg& m = triggerQueue_[tail % kTriggerQueueSize];
    if (m.kind == 0) {
      const int row = m.index;
      const int soundId = rows_[row].soundId.load(std::memory_order_acquire);
      const float gain = rows_[row].gain.load(std::memory_order_relaxed);
      const int group = rows_[row].chokeGroup.load(std::memory_order_relaxed);
      const Sound* sound =
          (soundId >= 0 && soundId < kMaxSounds) ? sounds_[soundId].load(std::memory_order_acquire) : nullptr;
      startVoice(voices, sound, m.velocity * gain, group, static_cast<double>(m.semis), true, row, 0, m.inputNs);
    } else {
      const Sound* sound = (m.index >= 0 && m.index < kMaxSounds)
                               ? sounds_[m.index].load(std::memory_order_acquire)
                               : nullptr;
      startVoice(voices, sound, m.velocity, m.chokeGroup, 0.0, true, -1, 0, m.inputNs);
    }
    tail++;
  }
  triggerTail_.store(tail, std::memory_order_release);
}

void EngineCore::triggerPatternEvent(Voice* voices, const RowEvent& ev) {
  if (ev.row < 0 || ev.row >= kMaxRows) return;
  if (rows_[ev.row].mute.load(std::memory_order_relaxed)) return;
  const int soundId = rows_[ev.row].soundId.load(std::memory_order_acquire);
  if (soundId < 0 || soundId >= kMaxSounds) return;
  const Sound* sound = sounds_[soundId].load(std::memory_order_acquire);
  const float gain = rows_[ev.row].gain.load(std::memory_order_relaxed);
  const int group = rows_[ev.row].chokeGroup.load(std::memory_order_relaxed);
  startVoice(voices, sound, ev.velocity * gain, group, static_cast<double>(ev.semis), false, ev.row, 0, 0);
}

void EngineCore::renderVoices(Voice* voices, float* out, int frames) {
  for (int i = 0; i < kMaxVoices; ++i) {
    Voice& v = voices[i];
    if (v.state == 0) continue;
    const Sound& snd = *v.sound;
    const int len = static_cast<int>(snd.pcm.size());
    const float* pcm = snd.pcm.data();
    double pos = v.pos;
    const double inc = v.inc;
    float env = v.env;
    int attackLeft = v.attackLeft;
    const float attackStep = v.attackStep;
    float fadeMul = v.fadeMul;
    const float fadeStep = v.fadeStep;
    int state = v.state;
    const float gainL = v.gain * v.panL;
    const float gainR = v.gain * v.panR;

    int n = 0;
    for (; n < frames; ++n) {
      if (state == 2) {
        fadeMul -= fadeStep;
        if (fadeMul <= 0.0f) {
          state = 0;
          break;
        }
      }
      if (pos >= static_cast<double>(len - 1)) {
        state = 0;
        break;
      }
      const float envOut = env;
      if (attackLeft > 0) {
        env += attackStep;
        attackLeft--;
        if (attackLeft == 0) env = 1.0f;
      }
      const int i0 = static_cast<int>(pos);
      const float frac = static_cast<float>(pos - static_cast<double>(i0));
      const float s = pcm[i0] + (pcm[i0 + 1] - pcm[i0]) * frac;
      float m = envOut * fadeMul;
      const int remaining = len - 1 - i0;
      if (remaining < endFadeFrames_) m *= static_cast<float>(remaining) / static_cast<float>(endFadeFrames_);
      const float s2 = s * m;
      out[n * 2] += s2 * gainL;
      out[n * 2 + 1] += s2 * gainR;
      pos += inc;
    }
    v.pos = pos;
    v.env = env;
    v.attackLeft = attackLeft;
    v.fadeMul = fadeMul;
    v.state = state;
    if (state == 0) {
      v.sound = nullptr;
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
  if (wantPlay && !playingAudio_) {
    playingAudio_ = true;
    anchorTick_ = 0.0;
    anchorFrame_ = f0;
    framesPerTick_ = static_cast<double>(sampleRate_) * 60.0 / (bpmAudio_ * 96.0);
  } else if (!wantPlay && playingAudio_) {
    playingAudio_ = false;
    for (Voice& v : voices_) {
      if (v.state == 1 || v.state == 2) startFade(v, stopFadeFrames_);
    }
    posStep_.store(-1, std::memory_order_release);
  }

  std::memset(out, 0, sizeof(float) * 2 * static_cast<size_t>(frames));

  // Live input is always applied at the first frame of the block.
  drainLiveTriggers(voices_, frames);

  if (playingAudio_) {
    ScheduledEvent sched[64];
    int nSched = 0;

    const double swing = static_cast<double>(swing_.load(std::memory_order_relaxed));
    const double swingTicks = (swing - 50.0) / 100.0 * 2.0 * kTicksPerStep;
    const double t0 = tickAt(f0);
    const double t1 = tickAt(f0 + frames);
    const PatternSnapshot* pat = pattern_.load(std::memory_order_acquire);

    if (pat != nullptr && pat->count > 0 && t1 > t0) {
      long long k0 = static_cast<long long>(std::floor(t0 / static_cast<double>(kLoopTicks)));
      long long k1 = static_cast<long long>(std::floor((t1 - 1e-9) / static_cast<double>(kLoopTicks)));
      if (k0 < 0) k0 = 0;
      for (long long k = k0; k <= k1; ++k) {
        const double base = static_cast<double>(k * kLoopTicks);
        for (int e = 0; e < pat->count; ++e) {
          const RowEvent& ev = pat->events[e];
          const double evTick = base + ev.tick + ((ev.step & 1) ? swingTicks : 0.0);
          const long long evFrame =
              anchorFrame_ + static_cast<long long>(std::llround((evTick - anchorTick_) * framesPerTick_));
          if (evFrame >= f0 && evFrame < f0 + frames) {
            if (nSched < 64) {
              sched[nSched].offset = static_cast<int>(evFrame - f0);
              sched[nSched].ev = ev;
              nSched++;
            }
          }
        }
      }
    }

    for (int i = 1; i < nSched; ++i) {
      ScheduledEvent key = sched[i];
      int j = i - 1;
      while (j >= 0 && sched[j].offset > key.offset) {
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
      triggerPatternEvent(voices_, sched[i].ev);
    }
    if (pos < frames) renderVoices(voices_, out + pos * 2, frames - pos);

    const double tickNow = tickAt(f0 + frames);
    double intoLoop = std::fmod(tickNow, static_cast<double>(kLoopTicks));
    if (intoLoop < 0.0) intoLoop += kLoopTicks;
    int step = static_cast<int>(intoLoop / kTicksPerStep);
    if (step >= kSteps) step = kSteps - 1;
    posStep_.store(step, std::memory_order_release);
  } else {
    renderVoices(voices_, out, frames);
  }

  limiter_.process(out, frames);
  frame_ += frames;
}

int EngineCore::renderOffline(float bpm, float swing, int loops, float tailSeconds,
                              std::vector<float>& out) {
  bpm = clampf(bpm, 30.0f, 300.0f);
  swing = clampf(swing, 50.0f, 75.0f);
  loops = clampi(loops, 1, 64);
  tailSeconds = clampf(tailSeconds, 0.0f, 20.0f);

  const PatternSnapshot* pat = pattern_.load(std::memory_order_acquire);
  std::vector<Voice> voices(kMaxVoices);
  Limiter lim;
  lim.prepare(sampleRate_);

  const double fpt = static_cast<double>(sampleRate_) * 60.0 / (static_cast<double>(bpm) * 96.0);
  const double swingTicks = (static_cast<double>(swing) - 50.0) / 100.0 * 2.0 * kTicksPerStep;
  const double totalTicks = static_cast<double>(loops) * kLoopTicks;
  const long long bodyFrames = static_cast<long long>(std::llround(totalTicks * fpt));
  const long long tailFrames = static_cast<long long>(std::llround(static_cast<double>(tailSeconds) * sampleRate_));
  const long long totalFrames = bodyFrames + tailFrames;
  out.assign(static_cast<size_t>(totalFrames) * 2, 0.0f);

  struct OfflineEvent {
    long long frame;
    RowEvent ev;
  };
  std::vector<OfflineEvent> events;
  if (pat != nullptr) {
    events.reserve(static_cast<size_t>(pat->count) * loops);
    for (int k = 0; k < loops; ++k) {
      const double base = static_cast<double>(k * kLoopTicks);
      for (int e = 0; e < pat->count; ++e) {
        const RowEvent& ev = pat->events[e];
        const double tick = base + ev.tick + ((ev.step & 1) ? swingTicks : 0.0);
        const long long f = static_cast<long long>(std::llround(tick * fpt));
        if (f >= 0 && f < bodyFrames) events.push_back({f, ev});
      }
    }
  }
  std::stable_sort(events.begin(), events.end(),
                   [](const OfflineEvent& a, const OfflineEvent& b) { return a.frame < b.frame; });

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
      triggerPatternEvent(voices.data(), events[next].ev);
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
