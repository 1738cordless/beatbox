#include "oboe_bridge.h"

#include <chrono>
#include <thread>

namespace beatbox {

OboeEngine::OboeEngine() {
  auto core = std::make_unique<EngineCore>(48000);
  audioCore_.store(core.get(), std::memory_order_release);
  core_ = std::move(core);
}

OboeEngine::~OboeEngine() { shutdown(); }

void OboeEngine::ensureCoreForRateLocked(int rate) {
  if (rate <= 0) rate = 48000;
  sampleRate_.store(rate, std::memory_order_release);
  std::lock_guard<std::mutex> api(apiMutex_);
  if (core_ && core_->sampleRate() == rate) return;
  auto core = std::make_unique<EngineCore>(rate);
  audioCore_.store(core.get(), std::memory_order_release);
  core_ = std::move(core);
}

bool OboeEngine::openLocked(int32_t* outResult) {
  struct Attempt {
    oboe::SharingMode sharing;
    oboe::PerformanceMode perf;
  };
  const Attempt attempts[] = {
      {oboe::SharingMode::Exclusive, oboe::PerformanceMode::LowLatency},
      {oboe::SharingMode::Shared, oboe::PerformanceMode::LowLatency},
      {oboe::SharingMode::Shared, oboe::PerformanceMode::None},
  };

  oboe::Result last = oboe::Result::ErrorInternal;
  for (const Attempt& a : attempts) {
    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output);
    builder.setPerformanceMode(a.perf);
    builder.setSharingMode(a.sharing);
    builder.setFormat(oboe::AudioFormat::Float);
    builder.setChannelCount(2);
    builder.setSampleRate(48000);
    builder.setUsage(oboe::Usage::Game);
    builder.setContentType(oboe::ContentType::Music);
    builder.setDataCallback(this);
    builder.setErrorCallback(this);

    std::shared_ptr<oboe::AudioStream> stream;
    oboe::Result result = builder.openStream(stream);
    if (result != oboe::Result::OK || !stream) {
      last = result;
      continue;
    }

    // Two bursts is the usual low-latency buffer. If the device refuses the
    // size request the stream keeps its default, so the result is ignored.
    const int32_t burst = stream->getFramesPerBurst();
    if (burst > 0) {
      stream->setBufferSizeInFrames(burst * 2);
    }

    result = stream->requestStart();
    if (result != oboe::Result::OK) {
      last = result;
      stream->close();
      continue;
    }

    stream_ = stream;
    ensureCoreForRateLocked(stream->getSampleRate());
    framesPerBurst_.store(stream->getFramesPerBurst(), std::memory_order_release);
    sharingMode_.store(static_cast<int>(stream->getSharingMode()), std::memory_order_release);
    performanceMode_.store(static_cast<int>(stream->getPerformanceMode()), std::memory_order_release);
    bufferFrames_.store(stream->getBufferSizeInFrames(), std::memory_order_release);
    lastResult_.store(0, std::memory_order_release);
    if (outResult) *outResult = 0;
    return true;
  }

  lastResult_.store(static_cast<int>(last), std::memory_order_release);
  if (outResult) *outResult = static_cast<int32_t>(last);
  return false;
}

void OboeEngine::closeLocked() {
  if (stream_) {
    stream_->stop();
    stream_->close();
    stream_.reset();
  }
}

int32_t OboeEngine::start() {
  std::lock_guard<std::mutex> lk(controlMutex_);
  if (shuttingDown_.load(std::memory_order_acquire)) return static_cast<int32_t>(oboe::Result::ErrorClosed);
  if (stream_ && state_.load(std::memory_order_acquire) == kReady) return 0;
  state_.store(kStarting, std::memory_order_release);
  int32_t result = 0;
  if (!openLocked(&result)) {
    state_.store(kError, std::memory_order_release);
    return result;
  }
  state_.store(kReady, std::memory_order_release);
  return 0;
}

void OboeEngine::stop() {
  std::lock_guard<std::mutex> lk(controlMutex_);
  if (state_.load(std::memory_order_acquire) == kReady) {
    state_.store(kStopped, std::memory_order_release);
  }
  closeLocked();
  audioCore_.load(std::memory_order_acquire)->requestPlay(false);
}

void OboeEngine::shutdown() {
  shuttingDown_.store(true, std::memory_order_release);
  std::lock_guard<std::mutex> lk(controlMutex_);
  closeLocked();
  state_.store(kStopped, std::memory_order_release);
}

int OboeEngine::xRunCount() const {
  // Never block the UI thread on the control mutex while a reconnect is in
  // progress: fall back to the last cached value.
  std::unique_lock<std::mutex> lk(const_cast<std::mutex&>(controlMutex_), std::try_to_lock);
  if (!lk.owns_lock() || !stream_) return xRuns_.load(std::memory_order_relaxed);
  auto result = stream_->getXRunCount();
  if (!result) return -1;
  xRuns_.store(result.value(), std::memory_order_relaxed);
  return result.value();
}

oboe::DataCallbackResult OboeEngine::onAudioReady(oboe::AudioStream* stream, void* audioData, int32_t numFrames) {
  auto* out = static_cast<float*>(audioData);
  EngineCore* core = audioCore_.load(std::memory_order_acquire);
  if (core != nullptr) {
    core->renderBlock(out, numFrames);
  } else {
    for (int32_t i = 0; i < numFrames * 2; ++i) out[i] = 0.0f;
  }
  if (stream && bufferFrames_.load(std::memory_order_relaxed) == 0) {
    bufferFrames_.store(stream->getBufferSizeInFrames(), std::memory_order_relaxed);
  }
  return oboe::DataCallbackResult::Continue;
}

void OboeEngine::onErrorBeforeClose(oboe::AudioStream* stream, oboe::Result error) {
  lastResult_.store(static_cast<int>(error), std::memory_order_release);
  state_.store(kReconnecting, std::memory_order_release);
}

void OboeEngine::onErrorAfterClose(oboe::AudioStream* stream, oboe::Result error) {
  // Oboe calls this on a non-audio thread after the broken stream is closed.
  handleDisconnect();
}

void OboeEngine::handleDisconnect() {
  std::lock_guard<std::mutex> lk(controlMutex_);
  if (shuttingDown_.load(std::memory_order_acquire)) return;
  if (state_.load(std::memory_order_acquire) == kStopped) return; // deliberate stop

  stream_.reset();
  state_.store(kReconnecting, std::memory_order_release);

  for (int attempt = 0; attempt < 5; ++attempt) {
    if (shuttingDown_.load(std::memory_order_acquire)) return;
    int32_t result = 0;
    if (openLocked(&result)) {
      state_.store(kReady, std::memory_order_release);
      return;
    }
    std::this_thread::sleep_for(std::chrono::milliseconds(150));
  }
  state_.store(kError, std::memory_order_release);
}

} // namespace beatbox
