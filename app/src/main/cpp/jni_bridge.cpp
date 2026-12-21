#include <jni.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <cstdio>
#include <memory>
#include <vector>
#include "AudioEngine.h"

namespace {
std::unique_ptr<cowfunk::AudioEngine> gEngine;

bool readAssetBytes(AAssetManager* mgr, const char* path, std::vector<uint8_t>& out) {
    AAsset* asset = AAssetManager_open(mgr, path, AASSET_MODE_BUFFER);
    if (!asset) return false;
    const off_t length = AAsset_getLength(asset);
    if (length <= 0) {
        AAsset_close(asset);
        return false;
    }
    out.resize(static_cast<size_t>(length));
    const int read = AAsset_read(asset, out.data(), static_cast<size_t>(length));
    AAsset_close(asset);
    return read == length;
}
} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeStart(
    JNIEnv* env, jobject /*thiz*/, jobject assetManager) {

    if (!gEngine) {
        gEngine = std::make_unique<cowfunk::AudioEngine>();
        AAssetManager* mgr = AAssetManager_fromJava(env, assetManager);

        // Minimal prototype sample bank: minor-third intervals across top 4 strings.
        const int stringRoots[] = {50, 53, 56, 59, 62, 65, 68, 71, 74};
        std::vector<uint8_t> bytes;
        for (int midi : stringRoots) {
            char path[64];
            snprintf(path, sizeof(path), "samples/note_%d.wav", midi);
            if (readAssetBytes(mgr, path, bytes)) {
                gEngine->addStringSample(bytes.data(), bytes.size(), midi);
            }
        }

        // Round-robin muted chucks split by stroke direction.
        for (int i = 0; i < 4; ++i) {
            char downPath[64];
            char upPath[64];
            snprintf(downPath, sizeof(downPath), "samples/chuck_down_%d.wav", i);
            snprintf(upPath, sizeof(upPath), "samples/chuck_up_%d.wav", i);
            if (readAssetBytes(mgr, downPath, bytes)) {
                gEngine->addChuckDownSample(bytes.data(), bytes.size());
            }
            if (readAssetBytes(mgr, upPath, bytes)) {
                gEngine->addChuckUpSample(bytes.data(), bytes.size());
            }
        }

        // Short fret slide / noise one-shots.
        for (int i = 0; i < 2; ++i) {
            char slidePath[64];
            snprintf(slidePath, sizeof(slidePath), "samples/slide_%d.wav", i);
            if (readAssetBytes(mgr, slidePath, bytes)) {
                gEngine->addSlideSample(bytes.data(), bytes.size());
            }
        }
    }

    return gEngine->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeStop(JNIEnv*, jobject) {
    if (gEngine) gEngine->stop();
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeSetPlaying(JNIEnv*, jobject, jboolean playing) {
    if (gEngine) gEngine->setPlaying(playing == JNI_TRUE);
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeSetChord(
    JNIEnv*, jobject, jint dNote, jint gNote, jint bNote, jint eNote) {
    if (gEngine) gEngine->setChord(dNote, gNote, bNote, eNote);
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeSetStep(
    JNIEnv*, jobject, jint index, jint type, jfloat velocity) {
    if (gEngine) {
        gEngine->setStep(index, static_cast<cowfunk::StepType>(type), velocity);
    }
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeTriggerStrum(
    JNIEnv*, jobject, jboolean down, jfloat velocity) {
    if (gEngine) gEngine->triggerManualStrum(down == JNI_TRUE, velocity);
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeTriggerChuck(
    JNIEnv*, jobject, jboolean down, jfloat velocity) {
    if (gEngine) gEngine->triggerManualChuck(down == JNI_TRUE, velocity);
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeChokeAll(JNIEnv*, jobject) {
    if (gEngine) gEngine->chokeAll();
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeSetBpm(JNIEnv*, jobject, jfloat bpm) {
    if (gEngine) gEngine->setBpm(bpm);
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeSetSwing(JNIEnv*, jobject, jfloat swing) {
    if (gEngine) gEngine->setSwing(swing);
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeSetStrumSpreadMs(JNIEnv*, jobject, jfloat ms) {
    if (gEngine) gEngine->setStrumSpreadMs(ms);
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeSetAutoWah(JNIEnv*, jobject, jfloat amount) {
    if (gEngine) gEngine->setAutoWah(amount);
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeSetCompressor(JNIEnv*, jobject, jfloat amount) {
    if (gEngine) gEngine->setCompressor(amount);
}

JNIEXPORT void JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeSetChorus(JNIEnv*, jobject, jfloat mix) {
    if (gEngine) gEngine->setChorus(mix);
}

JNIEXPORT jint JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeGetCurrentStep(JNIEnv*, jobject) {
    return gEngine ? gEngine->getCurrentStep() : 0;
}

} // extern "C"
