#include "WavLoader.h"
#include <cstring>

namespace cowfunk {

namespace {
inline uint16_t readU16LE(const uint8_t* p) {
    return static_cast<uint16_t>(p[0] | (p[1] << 8));
}

inline uint32_t readU32LE(const uint8_t* p) {
    return static_cast<uint32_t>(p[0] | (p[1] << 8) | (p[2] << 16) | (p[3] << 24));
}

inline int16_t readI16LE(const uint8_t* p) {
    return static_cast<int16_t>(readU16LE(p));
}
} // namespace

bool loadMonoWav16(const uint8_t* bytes, size_t size, int rootMidiNote, MonoSample& out) {
    out.valid = false;
    out.data.clear();
    out.midiNote = rootMidiNote;

    if (!bytes || size < 44) return false;
    if (std::memcmp(bytes, "RIFF", 4) != 0 || std::memcmp(bytes + 8, "WAVE", 4) != 0) {
        return false;
    }

    uint16_t audioFormat = 0;
    uint16_t numChannels = 0;
    uint32_t sampleRate = 0;
    uint16_t bitsPerSample = 0;
    const uint8_t* dataPtr = nullptr;
    uint32_t dataSize = 0;

    size_t offset = 12;
    while (offset + 8 <= size) {
        const uint8_t* chunkId = bytes + offset;
        const uint32_t chunkSize = readU32LE(bytes + offset + 4);
        offset += 8;
        if (chunkSize > size - offset) break;

        if (std::memcmp(chunkId, "fmt ", 4) == 0 && chunkSize >= 16) {
            audioFormat = readU16LE(bytes + offset);
            numChannels = readU16LE(bytes + offset + 2);
            sampleRate = readU32LE(bytes + offset + 4);
            bitsPerSample = readU16LE(bytes + offset + 14);
        } else if (std::memcmp(chunkId, "data", 4) == 0) {
            dataPtr = bytes + offset;
            dataSize = chunkSize;
        }
        const size_t pad = chunkSize & 1;
        if (pad > size - offset - chunkSize) break;
        offset += static_cast<size_t>(chunkSize) + pad;
    }

    if (audioFormat != 1 || numChannels != 1 || bitsPerSample != 16 ||
        sampleRate < 8000 || sampleRate > 192000 || !dataPtr || dataSize < 4) {
        return false;
    }

    const size_t numSamples = dataSize / 2;
    out.data.resize(numSamples);
    out.sampleRate = sampleRate;
    constexpr float kInv32768 = 1.0f / 32768.0f;
    for (size_t i = 0; i < numSamples; ++i) {
        out.data[i] = static_cast<float>(readI16LE(dataPtr + i * 2)) * kInv32768;
    }
    out.valid = true;
    return true;
}

} // namespace cowfunk
