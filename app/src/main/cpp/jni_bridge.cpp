#include <jni.h>
#include <android/asset_manager.h>
#include <android/asset_manager_jni.h>
#include <cstdio>
#include <fstream>
#include <memory>
#include <string>
#include <vector>
#include "AudioEngine.h"

namespace {
std::unique_ptr<cowfunk::AudioEngine> gEngine;

bool readFileBytes(const std::string& fullPath, std::vector<uint8_t>& out) {
    std::ifstream file(fullPath, std::ios::binary | std::ios::ate);
    if (!file.is_open()) return false;
    const std::streamsize size = file.tellg();
    if (size <= 0 || size > 32 * 1024 * 1024) return false;
    file.seekg(0, std::ios::beg);
    out.resize(static_cast<size_t>(size));
    return static_cast<bool>(file.read(reinterpret_cast<char*>(out.data()), size));
}

bool readAssetBytes(AAssetManager* mgr, const char* path, std::vector<uint8_t>& out) {
    if (!mgr) return false;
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

// Loads custom override from customDir/<filename> if present, otherwise falls back to APK assets.
// Returns true if loaded; sets usedCustom=true if the user override was used.
bool loadSampleWithOverride(
    AAssetManager* mgr,
    const std::string& customDir,
    const char* filename,
    std::vector<uint8_t>& out,
    bool& usedCustom) {

    usedCustom = false;
    if (!customDir.empty()) {
        std::string fullPath = customDir + "/" + filename;
        if (readFileBytes(fullPath, out)) {
            usedCustom = true;
            return true;
        }
    }
    std::string assetPath = std::string("samples/") + filename;
    return readAssetBytes(mgr, assetPath.c_str(), out);
}

int loadAllSamples(cowfunk::AudioEngine& engine, AAssetManager* mgr, const std::string& customDir) {
    engine.clearSamples();
    int customLoaded = 0;
    std::vector<uint8_t> bytes;
    bool usedCustom = false;

    const int stringRoots[] = {50, 53, 56, 59, 62, 65, 68, 71, 74};
    for (int midi : stringRoots) {
        char name[64];
        snprintf(name, sizeof(name), "note_%d.wav", midi);
        if (loadSampleWithOverride(mgr, customDir, name, bytes, usedCustom)) {
            engine.addStringSample(bytes.data(), bytes.size(), midi);
            if (usedCustom) customLoaded++;
        }
    }

    for (int i = 0; i < 4; ++i) {
        char downName[64];
        char upName[64];
        snprintf(downName, sizeof(downName), "chuck_down_%d.wav", i);
        snprintf(upName, sizeof(upName), "chuck_up_%d.wav", i);
        if (loadSampleWithOverride(mgr, customDir, downName, bytes, usedCustom)) {
            engine.addChuckDownSample(bytes.data(), bytes.size());
            if (usedCustom) customLoaded++;
        }
        if (loadSampleWithOverride(mgr, customDir, upName, bytes, usedCustom)) {
            engine.addChuckUpSample(bytes.data(), bytes.size());
            if (usedCustom) customLoaded++;
        }
    }

    for (int i = 0; i < 2; ++i) {
        char slideName[64];
        snprintf(slideName, sizeof(slideName), "slide_%d.wav", i);
        if (loadSampleWithOverride(mgr, customDir, slideName, bytes, usedCustom)) {
            engine.addSlideSample(bytes.data(), bytes.size());
            if (usedCustom) customLoaded++;
        }
    }

    return customLoaded;
}
} // namespace

extern "C" {

JNIEXPORT jboolean JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeStart(
    JNIEnv* env, jobject /*thiz*/, jobject assetManager, jstring customSamplesDir) {

    std::string customDir;
    if (customSamplesDir) {
        const char* chars = env->GetStringUTFChars(customSamplesDir, nullptr);
        if (chars) {
            customDir = chars;
            env->ReleaseStringUTFChars(customSamplesDir, chars);
        }
    }

    if (!gEngine) {
        gEngine = std::make_unique<cowfunk::AudioEngine>();
        AAssetManager* mgr = AAssetManager_fromJava(env, assetManager);
        loadAllSamples(*gEngine, mgr, customDir);
    }

    return gEngine->start() ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jint JNICALL
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeReloadSamples(
    JNIEnv* env, jobject /*thiz*/, jobject assetManager, jstring customSamplesDir) {

    if (!gEngine) return 0;
    std::string customDir;
    if (customSamplesDir) {
        const char* chars = env->GetStringUTFChars(customSamplesDir, nullptr);
        if (chars) {
            customDir = chars;
            env->ReleaseStringUTFChars(customSamplesDir, chars);
        }
    }

    // Safely stop stream before mutating sample vectors, then restart.
    gEngine->stop();
    AAssetManager* mgr = AAssetManager_fromJava(env, assetManager);
    const int customCount = loadAllSamples(*gEngine, mgr, customDir);
    gEngine->start();
    return customCount;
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
Java_com_cowfunk_guitar_audio_NativeAudioEngine_nativeSetCabMix(JNIEnv*, jobject, jfloat mix) {
    if (gEngine) gEngine->setCabMix(mix);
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
