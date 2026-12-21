# CowFunkGuitar

A low-latency Android sample-playback funk rhythm guitar instrument built with **Kotlin (Jetpack Compose)** for the UI and **C++17 (NDK) + Google Oboe** for the real-time audio engine.

## Overview

Instead of trying to synthesize clean electric guitar tone and muted 16th-note scratches from scratch, this app plays back **16-bit mono WAV samples** through a deterministic, sample-accurate sequencer and a lightweight real-time FX chain.

### Key Components
- **Sample-Playback Engine (`AudioEngine.cpp`):** 12-voice mono pool with linear pitch-shifting interpolation and per-string choke groups (strings D, G, B, high E, plus chucks and fret slides). Ringing notes are cut cleanly with a **4 ms linear fade-out** whenever a muted chuck or rest hits to eliminate DC clicks.
- **16th-Note Auto-Strummer:** Sample-counted clock running directly inside Oboe's `onAudioReady` callback. Supports downstrokes, upstrokes, muted chucks, rests, swing, velocity accents, and configurable per-string micro-delay strum spread (8–32 ms).
- **Round-Robin Chucks & Fret Slides:** Cycles through separate downstroke and upstroke muted-chuck recordings and probabilistically triggers short fret-slide noises on chord changes.
- **Funk Chord Voicing Mapper (`FunkChordMapper.kt`):** Maps chord pads (`m7`, `9`, `13`, `7sus4`) to compact top-4-string shapes instead of wide piano triads.
- **Funk FX Chain (`FunkFx.h`):**
  1. Envelope-follower auto-wah (resonant bandpass biquad)
  2. Fast peak compressor with makeup gain
  3. Mono-to-stereo chorus for width at the end of the chain

## Real-Time Audio Guidelines (Do Not Violate)

When extending this codebase, keep these rules intact:
1. **No UI-thread audio timers:** Never schedule 16th-note strums with Kotlin `delay()` or `Handler.postDelayed()`. Timing must remain sample-counted inside `onAudioReady`.
2. **No allocations, locks, or logging on the audio thread:** Avoid `new`, `malloc`, `std::vector` resizing, mutexes, and log calls in `onAudioReady`. Use `SpscQueue` for discrete UI-to-audio events and `std::atomic` for continuous parameters.
3. **Keep source samples mono 16-bit PCM:** Real electric guitars are mono before stereo FX. Keep WAV assets 16-bit mono (44.1 or 48 kHz), cap polyphony at 6–12 voices, and rely on stereo chorus/reverb at the output stage for width.

## Sample Pack Format

Audio assets live in `app/src/main/assets/samples/` (uncompressed in the APK):
- `note_<midi>.wav` — Clean single notes sampled every minor third (`50, 53, 56, 59, 62, 65, 68, 71, 74`), pitch-shifted ±1 semitone as needed.
- `chuck_down_0..3.wav` — 4 round-robin downstroke muted scratches.
- `chuck_up_0..3.wav` — 4 round-robin upstroke muted scratches.
- `slide_0..1.wav` — Short fret-slide / string-noise one-shots.

Placeholder prototype WAVs are already bundled. To regenerate them:
```bash
python3 tools/generate_placeholder_samples.py
```
For authentic tone, replace those files with real recorded 16-bit mono 48 kHz clean single-coil guitar samples using the same filenames.

## Build Requirements

- Android Studio (or Gradle 8.5+ with JDK 17+)
- Android SDK API 35 (`compileSdk = 35`, `minSdk = 26`)
- Android NDK + CMake 3.22.1+
- Google Oboe `1.9.3` (fetched automatically via Gradle Prefab)

Open `/home/antigravity/CowFunkGuitar` in Android Studio, sync Gradle, and run on a physical Android device for best AAudio low-latency performance.
