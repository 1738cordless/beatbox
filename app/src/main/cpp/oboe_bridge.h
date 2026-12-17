#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <mutex>

#include <oboe/Oboe.h>

#include "core/engine_core.h"

namespace beatbox {

// Owns the Oboe output stream and the EngineCore that feeds it.
class OboeEngine : public oboe::AudioStreamDataCallback, public oboe::AudioStreamErrorCallback {
 public:
  enum State : int {
    kStopped = 0,
    kStarting = 1,
    kReady = 2,
    kError = 3,
    kReconnecting = 4,
  };

  OboeEngine();
  ~OboeEngine() override;

  // Opens and starts the stream. Returns 0 on success, otherwise an Oboe result code.
  int32_t start();
  void stop();
  void shutdown();

  int state() const { return state_.load(std::memory_order_acquire); }
  int sampleRate() const { return sampleRate_.load(std::memory_order_acquire); }
  int framesPerBurst() const { return framesPerBurst_.load(std::memory_order_acquire); }
  int sharingMode() const { return sharingMode_.load(std::memory_order_acquire); }
  int performanceMode() const { return performanceMode_.load(std::memory_order_acquire); }
  int bufferSizeFrames() const { return bufferFrames_.load(std::memory_order_acquire); }
  int lastResult() const { return lastResult_.load(std::memory_order_acquire); }
  int xRunCount() const;

  // Thread-safe access to the core for JNI calls.
  template <typename Fn>
  auto withCore(Fn&& fn) -> decltype(fn(std::declval<EngineCore*>())) {
    std::lock_guard<std::mutex> lk(apiMutex_);
    return fn(core_.get());
  }

  // Oboe callbacks.
  oboe::DataCallbackResult onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) override;
  void onErrorBeforeClose(oboe::AudioStream* stream, oboe::Result error) override;
  void onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) override;

 private:
  bool openLocked(int32_t* outResult);
  void closeLocked();
  void ensureCoreForRateLocked(int rate);
  void handleDisconnect();

  std::mutex controlMutex_;
  std::mutex apiMutex_;
  std::shared_ptr<oboe::AudioStream> stream_;
  std::unique_ptr<EngineCore> core_;
  std::atomic<EngineCore*> audioCore_{nullptr};

  std::atomic<int> state_{kStopped};
  std::atomic<int> sampleRate_{48000};
  std::atomic<int> framesPerBurst_{0};
  std::atomic<int> sharingMode_{0};
  std::atomic<int> performanceMode_{0};
  std::atomic<int> bufferFrames_{0};
  mutable std::atomic<int> xRuns_{-1};
  std::atomic<int> lastResult_{0};
  std::atomic<bool> shuttingDown_{false};
};

} // namespace beatbox
