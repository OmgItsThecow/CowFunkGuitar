[English](README.md) | [Español](README.es.md)

# CowFunkGuitar

A low-latency Android sample-playback funk rhythm guitar instrument built with **Kotlin (Jetpack Compose)** and **C++17 (NDK) + Google Oboe**.

## Download

- **Supported platforms:** Android 8.0+ (`minSdk = 26`, `compileSdk = 35`) — `arm64-v8a`, `armeabi-v7a`, `x86_64`
- **Latest release:** [CowFunkGuitar Releases (`v1.0.4`)](https://github.com/OmgItsThecow/CowFunkGuitar/releases/latest)
- **Artifact:** Android APK (`CowFunkGuitar-v<version>.apk`, debug-signed, supports in-app auto-update)

## Features

- **Low-Latency Sample-Playback Engine (`AudioEngine.cpp`):** 12-voice mono pool with linear pitch-shifting interpolation, click-free voice stealing, and per-string choke groups (strings D, G, B, high E, plus chucks and fret slides). Ringing notes are cut cleanly with a **4 ms linear fade-out** whenever a muted chuck or rest hits.
- **Sample-Accurate 16th-Note Auto-Strummer:** Sequencer clock runs directly inside Oboe's `onAudioReady` callback with downstrokes, upstrokes, muted chucks, rests, swing, velocity accents, and configurable per-string micro-delay strum spread (8–32 ms).
- **Round-Robin Chucks & Fret Slides:** Cycles through separate downstroke and upstroke muted-chuck takes and probabilistically triggers short fret-slide noises on chord changes.
- **Funk Chord Voicing Mapper (`FunkChordMapper.kt`):** Maps chord pads or incoming MIDI chords (`m7`, `9`, `13`, `7sus4`) to compact top-4-string shapes instead of wide piano triads.
- **USB / Bluetooth MIDI Input (`MidiInputHandler.kt`):**
  - **C2–D2 (MIDI 36–38):** Keyswitch groove presets
  - **D#2 (MIDI 39):** Manual muted down-chuck
  - **E2 (MIDI 40):** Mute / choke all strings
  - **F2+ (MIDI 41+):** Single notes or held chords mapped to top-4-string funk voicings
- **Real-Time Funk FX Chain (`FunkFx.h`):**
  1. Envelope-follower auto-wah (resonant bandpass biquad)
  2. Fast peak compressor with makeup gain
  3. 64-tap clean 1x12 guitar cabinet IR (allocation-free FIR convolution)
  4. Mono-to-stereo chorus for stereo width at the output stage
- **In-App Custom WAV Sample Pack Import (`SamplePackManager.kt`):** Tap `WAV+` in the header to import your own 16-bit mono WAV recordings directly on your phone without rebuilding the APK.
- **In-App Auto-Updater (`AndroidAppUpdater.kt`):** Automatically checks GitHub Releases on startup (or manually via the version pill) and downloads/installs new APKs.

## Real-Time Audio Guidelines (Do Not Violate)

When extending this codebase, keep these rules intact:
1. **No UI-thread audio timers:** Never schedule 16th-note strums with Kotlin `delay()` or `Handler.postDelayed()`. Timing must remain sample-counted inside `onAudioReady`.
2. **No allocations, locks, or logging on the audio thread:** Avoid `new`, `malloc`, `std::vector` resizing, mutexes, and log calls in `onAudioReady`. Use `SpscQueue` for discrete UI-to-audio events and `std::atomic` for continuous parameters.
3. **Keep source samples mono 16-bit PCM:** Real electric guitars are mono before stereo FX. Keep WAV assets 16-bit mono (44.1 or 48 kHz), cap polyphony at 6–12 voices, and rely on stereo chorus/reverb at the output stage for width.

## Sample Pack Format

Built-in samples live in `app/src/main/assets/samples/` (uncompressed in the APK, ~1.4 MB total) and can be overridden in-app via `WAV+`:
- `note_<midi>.wav` — Real recorded clean Fender electric guitar single notes (CC0-1.0, FreePats `electric-guitar-FSBS-clean`) mapped every minor third (`50, 53, 56, 59, 62, 65, 68, 71, 74`), converted to 48 kHz 16-bit mono WAV.
- `chuck_down_0..3.wav` & `chuck_up_0..3.wav` — Real recorded electric guitar multi-string muted scratches (CC0-1.0, Karoryfer `shinyguitar`), 4 round-robin takes per stroke direction.
- `slide_0..1.wav` — Real recorded electric guitar fret/release noises (CC0-1.0, Karoryfer `shinyguitar`).

To regenerate fallback synthetic samples if needed:
```bash
python3 tools/generate_placeholder_samples.py
```

## Build & Setup

Requirements:
- Android Studio or Gradle `8.8+` with JDK `21`
- Android SDK API `35` (`compileSdk = 35`, `minSdk = 26`)
- Android NDK `27.0.12077973` + CMake `3.22.1`
- Google Oboe `1.9.3` (fetched automatically via Gradle Prefab)

```bash
gradle assembleDebug --no-daemon
```

The APK is output to `app/build/outputs/apk/debug/app-debug.apk`. Automated CI builds & GitHub Releases run via [`.github/workflows/build-apk.yml`](.github/workflows/build-apk.yml).

## Part of the Cow Music Suite

Explore all apps in the suite at [omgitsthecow.github.io](https://omgitsthecow.github.io).
