#pragma once

#include <cstdint>
#include <vector>

namespace cowfunk {

struct MonoSample {
    std::vector<float> data; // Preloaded off the audio thread; immutable during playback.
    uint32_t sampleRate = 48000;
    int midiNote = 60;       // Root MIDI note for pitched string samples.
    bool valid = false;
};

// Loads a 16-bit PCM mono WAV file from raw bytes (off the audio thread).
bool loadMonoWav16(const uint8_t* bytes, size_t size, int rootMidiNote, MonoSample& out);

} // namespace cowfunk
