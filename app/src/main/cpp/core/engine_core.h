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

constexpr int kMaxRows = 8;
constexpr int kSteps = 16;
constexpr int kTicksPerStep = 24;                 // 96 PPQ, sixteenth notes
constexpr int kLoopTicks = kSteps * kTicksPerStep; // 384 ticks = one bar
constexpr int kMaxVoices = 32;
constexpr int kMaxSounds = 64;
constexpr int kPatternSlots = 8;
constexpr int kMaxSongBars = 64;
constexpr int kMaxNotes = 32;   // 808 notes per pattern slot
constexpr int kBassRow = 5;     // row that hosts gated 808 notes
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

struct PatternNote {
  int startTick;    // 0..383 at 96 PPQ; no swing applied
  int lengthTicks;  // bass row: note-off at startTick + lengthTicks, clamped to the bar
  int semis;
  int slide;        // bass row: 1 = glide the sounding 808 instead of retriggering
  float velocity;
  int row = kBassRow; // target row 0..7; non-bass rows are one-shot triggers
};

struct Pattern {
  RowEvent events[kMaxRows * kSteps];
  int count = 0;
  PatternNote notes[kMaxNotes];
  int noteCount = 0;
};

// One immutable playlist snapshot: 8 pattern slots, song order, song mode and
// the active pattern. Non-audio threads clone it, mutate the clone and swap the
// pointer; the audio callback only ever reads the live pointer.
struct EngineSnapshot {
  Pattern patterns[kPatternSlots];
  int songOrder[kMaxSongBars];
  int songLen = 0;
  bool songMode = false;
  int activePattern = 0;

  EngineSnapshot() {
    for (int i = 0; i < kMaxSongBars; ++i) songOrder[i] = -1;
  }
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
  void setRowPan(int row, float pan);
  void setRowMute(int row, bool mute);
  void setRowParams(int row, int semitone, int trimMs, int attackMs, int releaseMs,
                    int cutoffHz, float drive, bool reverse);
  void setRowRepeat(int row, bool active);
  // One pattern slot. velocity/semis/nudges are kMaxRows*kSteps flat arrays
  // (velocity 0 = empty cell). notes is a flat array of 6-int records:
  // startTick, lengthTicks, semis, slide(0/1), velocityMilli, row(0..7).
  // Notes on kBassRow use the gated 808 semantics; notes on other rows are
  // one-shot triggers that honour that row's sound, gain, pan, mute and params.
  void setPattern(int index, const float* velocity, const int* semis, const int* nudges,
                  const int* notes, int notesLen);
  // Song order entries are pattern indices or -1 for a silent bar.
  void setSong(const int* order, int orderLen, bool songMode, int activePattern);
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
  int currentBar() const { return posBar_.load(std::memory_order_acquire); }
  // Copies the per-row peak levels of the last rendered block (kMaxRows floats).
  void getLevels(float* out) const;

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
    double incTarget = 1.0; // glide target for 808 slides
    int glideLeft = 0;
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
    int row = -1; // source row for level metering, -1 for preview sounds
    // Row DSP parameters resolved at voice start.
    float drive = 0.0f;
    float cutoffCoef = 0.0f; // 0 = filter bypassed
    float lp1 = 0.0f;
    float lp2 = 0.0f;
    bool reverse = false;
    int releaseLeft = -1;       // one-shot auto-release countdown (frames), -1 disabled
    int releaseFadeFrames = 1;  // fade length used by the one-shot release
    // Gated 808 note state.
    bool bass = false;
    bool loopWhileGated = false;
    bool gateHeld = false;
    uint64_t gateKey = 0;
  };

  struct RowRuntime {
    int semitone = 0;
    int trimMs = 0;
    int attackMs = 0;
    int releaseMs = 0;
    int cutoffHz = 0;
    float drive = 0.0f;
    bool reverse = false;
    float pan = 0.0f;
  };

  struct ScheduledEvent {
    int offset; // frames from block start
    int kind;   // 0 row hit / non-bass one-shot note, 1 808 note-off, 2 808 note-on
    int row;
    float velocity;
    int semis;
    int slide;
    uint64_t gateKey;
  };

  double tickAt(int64_t frame) const;
  RowRuntime readRow(int row) const;
  const Sound* soundFor(int soundId) const;

  void drainLiveTriggers(Voice* voices);
  void renderVoices(Voice* voices, float* out, int frames);
  Voice* pickVoice(Voice* voices);
  void configureVoice(Voice& v, const Sound* sound, float velocity, double totalSemis,
                      const RowRuntime& rt, int row);
  void startOneShot(Voice* voices, int row, float velocity, int semis, bool live,
                    int traceOffsetFrames, int64_t traceInputNs);
  void startPreview(Voice* voices, const Sound* sound, float velocity, int chokeGroup,
                    int64_t traceInputNs);
  void triggerBassNoteOn(Voice* voices, int row, float velocity, int semis, bool slide,
                         uint64_t gateKey);
  void triggerBassNoteOff(Voice* voices, uint64_t gateKey);
  void dispatchEvent(Voice* voices, int kind, int row, float velocity, int semis, int slide,
                     uint64_t gateKey);
  void startFade(Voice& v, int frames);

  int sampleRate_;
  int attackFrames_;
  int chokeFrames_;
  int stopFadeFrames_;
  int endFadeFrames_;
  int oneShotReleaseFrames_;
  int defaultBassReleaseFrames_;
  int glideFrames_;

  // Sound bank: pointers are swapped atomically, old objects are retired and
  // freed only when the engine is destroyed.
  std::atomic<const Sound*> sounds_[kMaxSounds];
  std::vector<std::unique_ptr<Sound>> retiredSounds_;
  std::mutex retireMutex_;

  // Playlist snapshot: swapped atomically, retired snapshots are freed in the
  // non-audio setters path or at destruction, never on the audio thread.
  std::atomic<const EngineSnapshot*> snapshot_{nullptr};
  std::vector<const EngineSnapshot*> retiredSnapshots_;
  std::mutex snapshotMutex_;

  struct RowConfig {
    std::atomic<int> soundId{-1};
    std::atomic<float> gain{1.0f};
    std::atomic<float> pan{0.0f};
    std::atomic<bool> mute{false};
    std::atomic<int> chokeGroup{0};
    std::atomic<int> semitone{0};
    std::atomic<int> trimMs{0};
    std::atomic<int> attackMs{0};
    std::atomic<int> releaseMs{0};
    std::atomic<int> cutoffHz{0};
    std::atomic<float> drive{0.0f};
    std::atomic<bool> reverse{false};
    std::atomic<bool> repeat{false};
  };
  RowConfig rows_[kMaxRows];

  std::atomic<float> levels_[kMaxRows];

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
  std::atomic<int> posBar_{-1};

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

  // Audio-thread voice level accumulator for the current block.
  float blockLevels_[kMaxRows];
  float* levelsTarget_ = nullptr;

  // Audio-thread note-repeat state. Playing uses the 24-tick grid; while
  // stopped each enabled row free-runs an anchored 24-tick grid.
  bool repeatPrev_[kMaxRows];
  double repeatFreeTick_[kMaxRows];

  void pushTrace(int64_t inputNs, int64_t renderNs, int offsetFrames, int row);
};

} // namespace beatbox
