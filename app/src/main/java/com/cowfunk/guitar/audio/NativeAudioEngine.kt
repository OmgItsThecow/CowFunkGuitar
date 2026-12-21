package com.cowfunk.guitar.audio

import android.content.res.AssetManager

object NativeAudioEngine {
    init {
        System.loadLibrary("cowfunk_audio")
    }

    external fun nativeStart(assetManager: AssetManager): Boolean
    external fun nativeStop()
    external fun nativeSetPlaying(playing: Boolean)
    external fun nativeSetChord(dNote: Int, gNote: Int, bNote: Int, eNote: Int)
    external fun nativeSetStep(index: Int, type: Int, velocity: Float)
    external fun nativeTriggerStrum(down: Boolean, velocity: Float)
    external fun nativeTriggerChuck(down: Boolean, velocity: Float)
    external fun nativeChokeAll()
    external fun nativeSetBpm(bpm: Float)
    external fun nativeSetSwing(swing: Float)
    external fun nativeSetStrumSpreadMs(ms: Float)
    external fun nativeSetAutoWah(amount: Float)
    external fun nativeSetCompressor(amount: Float)
    external fun nativeSetChorus(mix: Float)
    external fun nativeGetCurrentStep(): Int
}
