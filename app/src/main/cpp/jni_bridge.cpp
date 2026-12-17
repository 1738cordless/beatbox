#include <jni.h>

#include <cstdint>
#include <vector>

#include "oboe_bridge.h"

namespace {

inline beatbox::OboeEngine* engineFrom(jlong handle) {
  return reinterpret_cast<beatbox::OboeEngine*>(static_cast<intptr_t>(handle));
}

} // namespace

extern "C" {

JNIEXPORT jlong JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeCreate(JNIEnv*, jobject) {
  auto* engine = new beatbox::OboeEngine();
  return static_cast<jlong>(reinterpret_cast<intptr_t>(engine));
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeDestroy(JNIEnv*, jobject, jlong handle) {
  delete engineFrom(handle);
}

JNIEXPORT jint JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeStart(JNIEnv*, jobject, jlong handle) {
  auto* engine = engineFrom(handle);
  return engine ? engine->start() : -1;
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeStop(JNIEnv*, jobject, jlong handle) {
  auto* engine = engineFrom(handle);
  if (engine) engine->stop();
}

JNIEXPORT jintArray JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeGetStatus(JNIEnv* env, jobject,
                                                                                     jlong handle) {
  jint values[8] = {0, 48000, 0, 0, 0, -1, 0, 0};
  auto* engine = engineFrom(handle);
  if (engine) {
    values[0] = engine->state();
    values[1] = engine->sampleRate();
    values[2] = engine->framesPerBurst();
    values[3] = engine->sharingMode();
    values[4] = engine->performanceMode();
    values[5] = engine->xRunCount();
    values[6] = engine->bufferSizeFrames();
    values[7] = engine->lastResult();
  }
  jintArray out = env->NewIntArray(8);
  if (out) env->SetIntArrayRegion(out, 0, 8, values);
  return out;
}

JNIEXPORT jint JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeCreateSound(JNIEnv*, jobject, jlong handle) {
  auto* engine = engineFrom(handle);
  if (!engine) return -1;
  return engine->withCore([](beatbox::EngineCore* core) { return core->createSound(); });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeLoadSound(
    JNIEnv* env, jobject, jlong handle, jint id, jfloatArray pcm, jint sourceRate, jint chokeGroup) {
  auto* engine = engineFrom(handle);
  if (!engine || !pcm) return;
  const jsize n = env->GetArrayLength(pcm);
  if (n < 2) return;
  std::vector<float> samples(static_cast<size_t>(n));
  env->GetFloatArrayRegion(pcm, 0, n, samples.data());
  engine->withCore([&](beatbox::EngineCore* core) {
    core->loadSound(id, samples.data(), static_cast<int>(samples.size()), sourceRate, chokeGroup);
  });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSetRowSound(JNIEnv*, jobject, jlong handle,
                                                                                 jint row, jint soundId,
                                                                                 jint chokeGroup) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  engine->withCore([&](beatbox::EngineCore* core) { core->setRowSound(row, soundId, chokeGroup); });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSetRowGain(JNIEnv*, jobject, jlong handle,
                                                                                jint row, jfloat gain) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  engine->withCore([&](beatbox::EngineCore* core) { core->setRowGain(row, gain); });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSetRowPan(JNIEnv*, jobject, jlong handle,
                                                                               jint row, jfloat pan) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  engine->withCore([&](beatbox::EngineCore* core) { core->setRowPan(row, pan); });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSetRowMute(JNIEnv*, jobject, jlong handle,
                                                                                jint row, jboolean mute) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  engine->withCore([&](beatbox::EngineCore* core) { core->setRowMute(row, mute == JNI_TRUE); });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSetRowParams(
    JNIEnv*, jobject, jlong handle, jint row, jint semitone, jint trimMs, jint attackMs, jint releaseMs,
    jint cutoffHz, jfloat drive, jboolean reverse) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  engine->withCore([&](beatbox::EngineCore* core) {
    core->setRowParams(row, semitone, trimMs, attackMs, releaseMs, cutoffHz, drive, reverse == JNI_TRUE);
  });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSetRowRepeat(JNIEnv*, jobject, jlong handle,
                                                                                  jint row, jboolean active) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  engine->withCore([&](beatbox::EngineCore* core) { core->setRowRepeat(row, active == JNI_TRUE); });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSetPattern(
    JNIEnv* env, jobject, jlong handle, jint index, jfloatArray velocity, jintArray semis, jintArray nudges,
    jintArray notes) {
  auto* engine = engineFrom(handle);
  if (!engine || !velocity) return;
  const jsize n = env->GetArrayLength(velocity);
  if (n != beatbox::kMaxRows * beatbox::kSteps) return;
  std::vector<float> vel(static_cast<size_t>(n));
  std::vector<int> sem(static_cast<size_t>(n), 0);
  std::vector<int> nud(static_cast<size_t>(n), 0);
  env->GetFloatArrayRegion(velocity, 0, n, vel.data());
  if (semis && env->GetArrayLength(semis) == n) env->GetIntArrayRegion(semis, 0, n, reinterpret_cast<jint*>(sem.data()));
  if (nudges && env->GetArrayLength(nudges) == n) env->GetIntArrayRegion(nudges, 0, n, reinterpret_cast<jint*>(nud.data()));
  std::vector<int> noteVec;
  jsize noteLen = 0;
  if (notes) {
    noteLen = env->GetArrayLength(notes);
    if (noteLen > 0) {
      noteVec.resize(static_cast<size_t>(noteLen));
      env->GetIntArrayRegion(notes, 0, noteLen, reinterpret_cast<jint*>(noteVec.data()));
    }
  }
  engine->withCore([&](beatbox::EngineCore* core) {
    core->setPattern(index, vel.data(), sem.data(), nud.data(), noteVec.empty() ? nullptr : noteVec.data(),
                     static_cast<int>(noteVec.size()));
  });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSetSong(JNIEnv* env, jobject, jlong handle,
                                                                             jintArray order, jboolean songMode,
                                                                             jint activePattern) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  std::vector<int> ord;
  if (order) {
    const jsize n = env->GetArrayLength(order);
    if (n > 0) {
      ord.resize(static_cast<size_t>(n));
      env->GetIntArrayRegion(order, 0, n, reinterpret_cast<jint*>(ord.data()));
    }
  }
  engine->withCore([&](beatbox::EngineCore* core) {
    core->setSong(ord.empty() ? nullptr : ord.data(), static_cast<int>(ord.size()), songMode == JNI_TRUE,
                  activePattern);
  });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSetTempo(JNIEnv*, jobject, jlong handle,
                                                                              jfloat bpm) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  engine->withCore([&](beatbox::EngineCore* core) { core->setTempo(bpm); });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSetSwing(JNIEnv*, jobject, jlong handle,
                                                                              jfloat swing) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  engine->withCore([&](beatbox::EngineCore* core) { core->setSwing(swing); });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSetPlaying(JNIEnv*, jobject, jlong handle,
                                                                                jboolean playing) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  engine->withCore([&](beatbox::EngineCore* core) { core->requestPlay(playing == JNI_TRUE); });
}

JNIEXPORT jint JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeCurrentStep(JNIEnv*, jobject, jlong handle) {
  auto* engine = engineFrom(handle);
  if (!engine) return -1;
  return engine->withCore([](beatbox::EngineCore* core) { return core->currentStep(); });
}

JNIEXPORT jint JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeCurrentBar(JNIEnv*, jobject, jlong handle) {
  auto* engine = engineFrom(handle);
  if (!engine) return -1;
  return engine->withCore([](beatbox::EngineCore* core) { return core->currentBar(); });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeTriggerRow(JNIEnv*, jobject, jlong handle,
                                                                                jint row, jfloat velocity,
                                                                                jint semis,
                                                                                jlong eventTimeNanos) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  engine->withCore([&](beatbox::EngineCore* core) {
    core->enqueueLiveRow(row, velocity, static_cast<int64_t>(eventTimeNanos), semis);
  });
}

JNIEXPORT void JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeTriggerSound(JNIEnv*, jobject, jlong handle,
                                                                                  jint soundId, jfloat velocity,
                                                                                  jint chokeGroup,
                                                                                  jlong eventTimeNanos) {
  auto* engine = engineFrom(handle);
  if (!engine) return;
  engine->withCore([&](beatbox::EngineCore* core) {
    core->enqueuePreviewSound(soundId, velocity, chokeGroup, static_cast<int64_t>(eventTimeNanos));
  });
}

JNIEXPORT jlongArray JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeDrainTrace(JNIEnv* env, jobject,
                                                                                      jlong handle) {
  beatbox::TraceEntry entries[beatbox::kTraceQueueSize];
  int n = 0;
  auto* engine = engineFrom(handle);
  if (engine) {
    n = engine->withCore([&](beatbox::EngineCore* core) { return core->drainTrace(entries, beatbox::kTraceQueueSize); });
  }
  std::vector<jlong> flat(static_cast<size_t>(n) * 4);
  for (int i = 0; i < n; ++i) {
    flat[i * 4 + 0] = static_cast<jlong>(entries[i].inputNs);
    flat[i * 4 + 1] = static_cast<jlong>(entries[i].renderNs);
    flat[i * 4 + 2] = static_cast<jlong>(entries[i].blockOffsetFrames);
    flat[i * 4 + 3] = static_cast<jlong>(entries[i].row);
  }
  jlongArray out = env->NewLongArray(static_cast<jsize>(flat.size()));
  if (out && !flat.empty()) {
    env->SetLongArrayRegion(out, 0, static_cast<jsize>(flat.size()), flat.data());
  }
  return out;
}

JNIEXPORT jfloatArray JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeGetLevels(JNIEnv* env, jobject,
                                                                                      jlong handle) {
  jfloat values[beatbox::kMaxRows];
  for (int r = 0; r < beatbox::kMaxRows; ++r) values[r] = 0.0f;
  auto* engine = engineFrom(handle);
  if (engine) {
    engine->withCore([&](beatbox::EngineCore* core) { core->getLevels(values); });
  }
  jfloatArray out = env->NewFloatArray(beatbox::kMaxRows);
  if (out) env->SetFloatArrayRegion(out, 0, beatbox::kMaxRows, values);
  return out;
}

JNIEXPORT jfloatArray JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeRenderOffline(
    JNIEnv* env, jobject, jlong handle, jfloat bpm, jfloat swing, jint loops, jfloat tailSeconds) {
  auto* engine = engineFrom(handle);
  std::vector<float> out;
  if (engine) {
    engine->withCore([&](beatbox::EngineCore* core) {
      core->renderOffline(bpm, swing, loops, tailSeconds, out);
    });
  }
  jfloatArray result = env->NewFloatArray(static_cast<jsize>(out.size()));
  if (result && !out.empty()) {
    env->SetFloatArrayRegion(result, 0, static_cast<jsize>(out.size()), out.data());
  }
  return result;
}

JNIEXPORT jint JNICALL Java_com_beatbox_app_audio_NativeEngine_nativeSampleRate(JNIEnv*, jobject, jlong handle) {
  auto* engine = engineFrom(handle);
  return engine ? engine->sampleRate() : 48000;
}

} // extern "C"
