// Beatbox audio engine core: sample playback, pattern scheduling, limiting.
// This file has no Android dependencies so the same code can be built for
// Android (Oboe) and exercised by the host test harness in tools/.
#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>
#include <vector>

namespace beatbox {

constexpr int kMaxRows = 6;
constexpr int kSteps = 16;
constexpr int kTicksPerStep = 24;                 // 96 PPQ, sixteenth notes
constexpr int kLoopTicks = kSteps * kTicksPerStep; // 384 ticks = one bar
constexpr int kMaxVoices = 32;
constexpr int kMaxSounds = 64;
constexpr int kTriggerQueueSize = 64;
constexpr int kTraceQueueSize = 64;

struct Sound {
  std::vector<float> pcm; // mono, already at the engine sample rate
  int chokeGroup = 0;
};

struct RowEvent {
  int row;
  int step;
  double tick;
  float velocity;
  int semis;
};

struct PatternSnapshot {
  RowEvent events[kMaxRows * kSteps];
  int count = 0;
};

struct TraceEntry {
  int64_t inputNs;
  int64_t renderNs;
  int32_t blockOffsetFrames;
  int32_t row;
};

struct TriggerMsg {
  int kind; // 0 = row, 1 = sound preview
  int index;
  float velocity;
  int semis;
  int chokeGroup;
  int64_t inputNs;
};

class Limiter {
 public:
  void prepare(int sampleRate);
  void process(float* interleavedStereo, int frames);
  void reset();

 private:
  int sampleRate_ = 48000;
  int delayLen_ = 0;
  int writeIdx_ = 0;
  int window_ = 0;
  std::vector<float> delayL_;
  std::vector<float> delayR_;
  std::vector<float> dqVal_;
  std::vector<int> dqFrame_;
  int dqHead_ = 0;
  int dqCount_ = 0;
  int sampleIndex_ = 0;
  float control_ = 1.0f;
  float smooth_ = 1.0f;
  float attackCoef_ = 0.0f;
  float releaseCoef_ = 0.0f;
  float threshold_ = 0.89f; // -1 dBFS
};

class EngineCore {
 public:
  explicit EngineCore(int sampleRate);
  ~EngineCore();

  EngineCore(const EngineCore&) = delete;
  EngineCore& operator=(const EngineCore&) = delete;

  int sampleRate() const { return sampleRate_; }

  // ---- Called from non-audio threads ----
  int createSound();
  void loadSound(int id, const float* monoPcm, int frames, int sourceRate, int chokeGroup);
  void setRowSound(int row, int soundId, int chokeGroup);
  void setRowGain(int row, float gain);
  void setRowMute(int row, bool mute);
  // velocity is rows*steps floats; 0 marks an empty cell. semis/nudges are optional.
  void commitPattern(const float* velocity, const int* semis, const int* nudges);
  void setTempo(float bpm);
  void setSwing(float percent);
  void requestPlay(bool play);
  void enqueueLiveRow(int row, float velocity, int64_t inputTimeNs, int semis = 0);
  void enqueuePreviewSound(int soundId, float velocity, int chokeGroup, int64_t inputTimeNs);
  int drainTrace(TraceEntry* out, int maxEntries);

  // ---- Called from the audio thread only ----
  void renderBlock(float* interleavedStereo, int frames);

  // ---- State for UI ----
  bool isPlaying() const { return playRequest_.load(std::memory_order_acquire); }
  int currentStep() const { return posStep_.load(std::memory_order_acquire); }

  // ---- Offline render for WAV export. Call while transport is stopped. ----
  // Stereo interleaved float output, includes tail. Returns total frames.
  int renderOffline(float bpm, float swing, int loops, float tailSeconds,
                    std::vector<float>& outStereo);

  // Diagnostics for host tests.
  uint64_t totalFramesRendered() const { return frame_; }

 private:
  struct Voice {
    const Sound* sound = nullptr;
    double pos = 0.0;
    double inc = 1.0;
    float gain = 1.0f;
    float panL = 1.0f;
    float panR = 1.0f;
    int state = 0; // 0 idle, 1 active, 2 fading out
    int attackLeft = 0;
    float attackStep = 0.0f;
    float env = 0.0f;
    float fadeMul = 1.0f;
    float fadeStep = 0.0f;
    int chokeGroup = 0;
    uint64_t age = 0;
  };

  struct ScheduledEvent {
    int offset;
    RowEvent ev;
  };

  double tickAt(int64_t frame) const;

  void drainLiveTriggers(Voice* voices, int frames);
  void renderVoices(Voice* voices, float* out, int frames);
  Voice* pickVoice(Voice* voices);
  void startVoice(Voice* voices, const Sound* sound, float velocity, int chokeGroup,
                  double semis, bool live, int traceRow, int traceOffsetFrames,
                  int64_t traceInputNs);
  void triggerPatternEvent(Voice* voices, const RowEvent& ev);
  void startFade(Voice& v, int frames);

  int sampleRate_;
  int attackFrames_;
  int chokeFrames_;
  int stopFadeFrames_;
  int endFadeFrames_;

  // Sound bank: pointers are swapped atomically, old objects are retired and
  // freed only when the engine is destroyed.
  std::atomic<const Sound*> sounds_[kMaxSounds];
  std::vector<std::unique_ptr<Sound>> retiredSounds_;
  std::mutex retireMutex_;

  std::atomic<const PatternSnapshot*> pattern_{nullptr};
  std::vector<const PatternSnapshot*> retiredPatterns_;

  struct RowConfig {
    std::atomic<int> soundId{-1};
    std::atomic<float> gain{1.0f};
    std::atomic<bool> mute{false};
    std::atomic<int> chokeGroup{0};
  };
  RowConfig rows_[kMaxRows];

  // SPSC trigger queue (UI thread producer, audio thread consumer).
  TriggerMsg triggerQueue_[kTriggerQueueSize];
  std::atomic<uint32_t> triggerHead_{0};
  std::atomic<uint32_t> triggerTail_{0};

  // SPSC trace queue (audio thread producer, UI thread consumer).
  TraceEntry traceQueue_[kTraceQueueSize];
  std::atomic<uint32_t> traceHead_{0};
  std::atomic<uint32_t> traceTail_{0};

  std::atomic<float> tempo_{140.0f};
  std::atomic<float> swing_{50.0f};
  std::atomic<bool> playRequest_{false};
  std::atomic<int> posStep_{-1};

  // Audio-thread transport state.
  Voice voices_[kMaxVoices];
  Limiter limiter_;
  int64_t frame_ = 0;
  bool playingAudio_ = false;
  double anchorTick_ = 0.0;
  int64_t anchorFrame_ = 0;
  double framesPerTick_ = 1.0;
  double bpmAudio_ = 140.0;
  uint64_t ageCounter_ = 0;

  void pushTrace(int64_t inputNs, int64_t renderNs, int offsetFrames, int row);
};

} // namespace beatbox
