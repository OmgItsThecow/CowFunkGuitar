#pragma once

#include <atomic>
#include <cstdint>
#include <memory>
#include <vector>
#include <oboe/Oboe.h>

#include "FunkFx.h"
#include "SpscQueue.h"
#include "WavLoader.h"

namespace cowfunk {

enum class StepType : uint8_t {
    Rest = 0,
    DownStrum = 1,
    UpStrum = 2,
    DownChuck = 3,
    UpChuck = 4
};

struct StepEvent {
    StepType type = StepType::Rest;
    float velocity = 0.8f; // 0.0 - 1.0
};

enum class CommandType : uint8_t {
    SetPlaying = 0,
    SetChord = 1,
    SetStep = 2,
    TriggerManualStrum = 3,
    TriggerManualChuck = 4,
    ChokeAll = 5
};

struct AudioCommand {
    CommandType type = CommandType::ChokeAll;
    int32_t arg0 = 0;       // playing flag / step index / down-or-up
    int32_t arg1 = 0;       // step type enum id
    int32_t notes[4]{};     // MIDI notes for top 4 strings (D, G, B, E)
    float value = 0.0f;     // velocity
};

struct Voice {
    const MonoSample* sample = nullptr;
    double position = 0.0;
    double pitchRatio = 1.0;
    float gain = 0.0f;
    float chokeEnv = 1.0f;
    float chokeStep = 0.0f;
    int chokeGroup = -1; // 0..3 for strings D,G,B,E; 4 for chucks; 5 for fret slides
    bool active = false;
    bool choking = false;
    int delaySamples = 0; // Per-string strum micro-delay countdown
};

class AudioEngine : public oboe::AudioStreamCallback {
public:
    static constexpr int kMaxVoices = 12;
    static constexpr int kNumStrings = 4;
    static constexpr int kStepsPerBar = 16;

    AudioEngine();
    ~AudioEngine() override;

    bool start();
    void stop();

    // Sample loading (call from non-audio thread before start() or when stopped).
    void clearSamples();
    void addStringSample(const uint8_t* wavBytes, size_t size, int rootMidiNote);
    void addChuckDownSample(const uint8_t* wavBytes, size_t size);
    void addChuckUpSample(const uint8_t* wavBytes, size_t size);
    void addSlideSample(const uint8_t* wavBytes, size_t size);

    // Lock-free UI -> Audio thread controls.
    void setPlaying(bool playing);
    void setChord(int dNote, int gNote, int bNote, int eNote);
    void setStep(int index, StepType type, float velocity);
    void triggerManualStrum(bool down, float velocity);
    void triggerManualChuck(bool down, float velocity);
    void chokeAll();

    // Atomic continuous parameters.
    void setBpm(float bpm) noexcept { bpm_.store(bpm, std::memory_order_relaxed); }
    void setSwing(float swing) noexcept { swing_.store(swing, std::memory_order_relaxed); }
    void setStrumSpreadMs(float ms) noexcept { strumSpreadMs_.store(ms, std::memory_order_relaxed); }
    void setAutoWah(float amount) noexcept { autoWah_.store(amount, std::memory_order_relaxed); }
    void setCompressor(float amount) noexcept { compressor_.store(amount, std::memory_order_relaxed); }
    void setCabMix(float mix) noexcept { cabMix_.store(mix, std::memory_order_relaxed); }
    void setChorus(float mix) noexcept { chorus_.store(mix, std::memory_order_relaxed); }
    void setMasterGain(float gain) noexcept { masterGain_.store(gain, std::memory_order_relaxed); }
    int getCurrentStep() const noexcept { return currentStepAtomic_.load(std::memory_order_relaxed); }

    oboe::DataCallbackResult onAudioReady(
        oboe::AudioStream* audioStream,
        void* audioData,
        int32_t numFrames) override;

    void onErrorAfterClose(oboe::AudioStream* audioStream, oboe::Result error) override;

private:
    void drainCommands() noexcept;
    void triggerStep(const StepEvent& step) noexcept;
    void triggerChordStrum(bool down, float velocity) noexcept;
    void triggerChuck(bool down, float velocity) noexcept;
    void triggerSlide(float velocity) noexcept;
    void chokeGroup(int group) noexcept;
    void chokeStringsAndChucks() noexcept;
    void startVoice(const MonoSample* sample, int targetMidi, float gain, int group, int delaySamples) noexcept;
    const MonoSample* findClosestStringSample(int targetMidi) const noexcept;
    float nextRandom01() noexcept;

    std::shared_ptr<oboe::AudioStream> stream_;
    float sampleRate_ = 48000.0f;

    // Sample banks (immutable once audio stream starts).
    std::vector<MonoSample> stringSamples_;
    std::vector<MonoSample> chuckDownSamples_;
    std::vector<MonoSample> chuckUpSamples_;
    std::vector<MonoSample> slideSamples_;

    // Preallocated voice pool.
    Voice voices_[kMaxVoices]{};
    uint32_t voiceCursor_ = 0;

    // Sequencer state (audio thread owned).
    StepEvent pattern_[kStepsPerBar]{};
    int chordNotes_[kNumStrings]{52, 55, 59, 62}; // Default Em7 matching UI pad 0
    bool playing_ = false;
    int currentStep_ = 0;
    double samplesUntilNextStep_ = 0.0;
    uint32_t chuckDownRR_ = 0;
    uint32_t chuckUpRR_ = 0;
    uint32_t slideRR_ = 0;
    uint32_t rngState_ = 0x12345678u;

    // FX chain.
    EnvelopeAutoWah wah_;
    FastCompressor comp_;
    CleanCabIR cabIr_;
    StereoChorus chorusFx_;

    // Lock-free UI -> Audio queue.
    SpscQueue<AudioCommand, 128> commandQueue_;

    // Atomic parameters.
    std::atomic<float> bpm_{116.0f};
    std::atomic<float> swing_{0.12f};
    std::atomic<float> strumSpreadMs_{18.0f};
    std::atomic<float> autoWah_{0.35f};
    std::atomic<float> compressor_{0.45f};
    std::atomic<float> cabMix_{0.65f};
    std::atomic<float> chorus_{0.25f};
    std::atomic<float> masterGain_{0.8f};
    std::atomic<int> currentStepAtomic_{0};
    std::atomic<bool> isStopping_{false};
};

} // namespace cowfunk
