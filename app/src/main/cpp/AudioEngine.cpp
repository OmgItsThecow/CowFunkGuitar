#include "AudioEngine.h"

#include <algorithm>
#include <cmath>
#include <cstdlib>

namespace cowfunk {

namespace {
constexpr float kChokeFadeMs = 4.0f; // 3-5 ms fade-out to prevent DC clicks.
}

AudioEngine::AudioEngine() {
    // Default funky 16th-note groove (0..15).
    for (int i = 0; i < kStepsPerBar; ++i) {
        pattern_[i] = {StepType::Rest, 0.0f};
    }
    pattern_[0]  = {StepType::DownStrum, 1.0f};
    pattern_[2]  = {StepType::DownChuck, 0.65f};
    pattern_[3]  = {StepType::UpStrum,   0.80f};
    pattern_[4]  = {StepType::DownChuck, 0.70f};
    pattern_[6]  = {StepType::DownStrum, 0.90f};
    pattern_[7]  = {StepType::UpChuck,   0.60f};
    pattern_[8]  = {StepType::DownStrum, 0.95f};
    pattern_[10] = {StepType::DownChuck, 0.70f};
    pattern_[11] = {StepType::UpStrum,   0.85f};
    pattern_[12] = {StepType::DownChuck, 0.75f};
    pattern_[14] = {StepType::DownStrum, 0.90f};
    pattern_[15] = {StepType::UpStrum,   0.70f};
}

AudioEngine::~AudioEngine() {
    stop();
}

bool AudioEngine::start() {
    isStopping_.store(false, std::memory_order_release);
    if (stream_) {
        stop();
        isStopping_.store(false, std::memory_order_release);
    }

    oboe::AudioStreamBuilder builder;
    builder.setDirection(oboe::Direction::Output)
           ->setPerformanceMode(oboe::PerformanceMode::LowLatency)
           ->setSharingMode(oboe::SharingMode::Exclusive)
           ->setFormat(oboe::AudioFormat::Float)
           ->setChannelCount(oboe::ChannelCount::Stereo)
           ->setCallback(this);

    oboe::Result result = builder.openStream(stream_);
    if (result != oboe::Result::OK) {
        stream_.reset();
        return false;
    }

    const int32_t sr = stream_->getSampleRate();
    sampleRate_ = (sr > 0) ? static_cast<float>(sr) : 48000.0f;
    wah_.setSampleRate(sampleRate_);
    comp_.setSampleRate(sampleRate_);
    cabIr_.setSampleRate(sampleRate_);
    chorusFx_.setSampleRate(sampleRate_);
    samplesUntilNextStep_ = 0.0;

    result = stream_->requestStart();
    if (result != oboe::Result::OK) {
        stream_->close();
        stream_.reset();
        return false;
    }
    return true;
}

void AudioEngine::stop() {
    isStopping_.store(true, std::memory_order_release);
    if (stream_) {
        stream_->stop();
        stream_->close();
        stream_.reset();
    }
    playing_ = false;
    currentStep_ = 0;
    samplesUntilNextStep_ = 0.0;
    wah_.reset();
    comp_.reset();
    cabIr_.reset();
    chorusFx_.reset();
    for (auto& v : voices_) {
        v.active = false;
        v.choking = false;
        v.sample = nullptr;
    }
}

void AudioEngine::clearSamples() {
    stringSamples_.clear();
    chuckDownSamples_.clear();
    chuckUpSamples_.clear();
    slideSamples_.clear();
    chuckDownRR_ = 0;
    chuckUpRR_ = 0;
    slideRR_ = 0;
}

void AudioEngine::addStringSample(const uint8_t* wavBytes, size_t size, int rootMidiNote) {
    MonoSample sample;
    if (loadMonoWav16(wavBytes, size, rootMidiNote, sample)) {
        stringSamples_.push_back(std::move(sample));
    }
}

void AudioEngine::addChuckDownSample(const uint8_t* wavBytes, size_t size) {
    MonoSample sample;
    if (loadMonoWav16(wavBytes, size, 0, sample)) {
        chuckDownSamples_.push_back(std::move(sample));
    }
}

void AudioEngine::addChuckUpSample(const uint8_t* wavBytes, size_t size) {
    MonoSample sample;
    if (loadMonoWav16(wavBytes, size, 0, sample)) {
        chuckUpSamples_.push_back(std::move(sample));
    }
}

void AudioEngine::addSlideSample(const uint8_t* wavBytes, size_t size) {
    MonoSample sample;
    if (loadMonoWav16(wavBytes, size, 0, sample)) {
        slideSamples_.push_back(std::move(sample));
    }
}

void AudioEngine::setPlaying(bool playing) {
    AudioCommand cmd{};
    cmd.type = CommandType::SetPlaying;
    cmd.arg0 = playing ? 1 : 0;
    commandQueue_.push(cmd);
}

void AudioEngine::setChord(int dNote, int gNote, int bNote, int eNote) {
    AudioCommand cmd{};
    cmd.type = CommandType::SetChord;
    cmd.notes[0] = dNote;
    cmd.notes[1] = gNote;
    cmd.notes[2] = bNote;
    cmd.notes[3] = eNote;
    commandQueue_.push(cmd);
}

void AudioEngine::setStep(int index, StepType type, float velocity) {
    if (index < 0 || index >= kStepsPerBar) return;
    AudioCommand cmd{};
    cmd.type = CommandType::SetStep;
    cmd.arg0 = index;
    cmd.arg1 = static_cast<int32_t>(type);
    cmd.value = velocity;
    commandQueue_.push(cmd);
}

void AudioEngine::triggerManualStrum(bool down, float velocity) {
    AudioCommand cmd{};
    cmd.type = CommandType::TriggerManualStrum;
    cmd.arg0 = down ? 1 : 0;
    cmd.value = velocity;
    commandQueue_.push(cmd);
}

void AudioEngine::triggerManualChuck(bool down, float velocity) {
    AudioCommand cmd{};
    cmd.type = CommandType::TriggerManualChuck;
    cmd.arg0 = down ? 1 : 0;
    cmd.value = velocity;
    commandQueue_.push(cmd);
}

void AudioEngine::chokeAll() {
    AudioCommand cmd{};
    cmd.type = CommandType::ChokeAll;
    commandQueue_.push(cmd);
}

void AudioEngine::drainCommands() noexcept {
    AudioCommand cmd;
    while (commandQueue_.pop(cmd)) {
        switch (cmd.type) {
            case CommandType::SetPlaying:
                playing_ = (cmd.arg0 != 0);
                if (playing_) {
                    currentStep_ = 0;
                    samplesUntilNextStep_ = 0.0;
                } else {
                    chokeStringsAndChucks();
                }
                break;

            case CommandType::SetChord: {
                bool changed = false;
                for (int s = 0; s < kNumStrings; ++s) {
                    if (chordNotes_[s] != cmd.notes[s]) changed = true;
                    chordNotes_[s] = cmd.notes[s];
                }
                // Probabilistic fret slide noise on chord change.
                if (changed && !slideSamples_.empty() && nextRandom01() < 0.28f) {
                    triggerSlide(0.45f);
                }
                break;
            }

            case CommandType::SetStep:
                if (cmd.arg0 >= 0 && cmd.arg0 < kStepsPerBar &&
                    cmd.arg1 >= static_cast<int32_t>(StepType::Rest) &&
                    cmd.arg1 <= static_cast<int32_t>(StepType::UpChuck)) {
                    pattern_[cmd.arg0].type = static_cast<StepType>(cmd.arg1);
                    pattern_[cmd.arg0].velocity = std::max(0.0f, std::min(1.0f, cmd.value));
                }
                break;

            case CommandType::TriggerManualStrum:
                triggerChordStrum(cmd.arg0 != 0, cmd.value);
                break;

            case CommandType::TriggerManualChuck:
                triggerChuck(cmd.arg0 != 0, cmd.value);
                break;

            case CommandType::ChokeAll:
                chokeStringsAndChucks();
                break;
        }
    }
}

void AudioEngine::triggerStep(const StepEvent& step) noexcept {
    switch (step.type) {
        case StepType::Rest:
            chokeStringsAndChucks();
            break;
        case StepType::DownStrum:
            triggerChordStrum(true, step.velocity);
            break;
        case StepType::UpStrum:
            triggerChordStrum(false, step.velocity);
            break;
        case StepType::DownChuck:
            triggerChuck(true, step.velocity);
            break;
        case StepType::UpChuck:
            triggerChuck(false, step.velocity);
            break;
    }
}

void AudioEngine::triggerChordStrum(bool down, float velocity) noexcept {
    const float spreadMs = std::max(0.0f, std::min(60.0f, strumSpreadMs_.load(std::memory_order_relaxed)));
    const int totalSpreadSamples = static_cast<int>((spreadMs * 0.001f) * sampleRate_);
    const int perStringDelay = totalSpreadSamples / (kNumStrings - 1);

    for (int i = 0; i < kNumStrings; ++i) {
        const int stringIdx = down ? i : (kNumStrings - 1 - i);
        const int targetMidi = chordNotes_[stringIdx];
        const MonoSample* sample = findClosestStringSample(targetMidi);
        if (!sample) continue;

        chokeGroup(stringIdx);
        const int delay = i * perStringDelay;
        const float stringGain = velocity * (down ? (0.85f + 0.05f * i) : (0.95f - 0.05f * i)) * 0.34f;
        startVoice(sample, targetMidi, stringGain, stringIdx, delay);
    }
}

void AudioEngine::triggerChuck(bool down, float velocity) noexcept {
    // Muted chuck cuts ringing strings dead with 4 ms fade-out.
    chokeStringsAndChucks();

    const auto& bank = down ? chuckDownSamples_ : chuckUpSamples_;
    if (bank.empty()) return;

    uint32_t& rr = down ? chuckDownRR_ : chuckUpRR_;
    const MonoSample& sample = bank[rr % bank.size()];
    rr++;

    startVoice(&sample, sample.midiNote, velocity * 0.72f, 4, 0);
}

void AudioEngine::triggerSlide(float velocity) noexcept {
    if (slideSamples_.empty()) return;
    const MonoSample& sample = slideSamples_[slideRR_ % slideSamples_.size()];
    slideRR_++;
    startVoice(&sample, sample.midiNote, velocity * 0.35f, 5, 0);
}

void AudioEngine::chokeGroup(int group) noexcept {
    const float fadeSamples = std::max(1.0f, (kChokeFadeMs * 0.001f) * sampleRate_);
    const float step = 1.0f / fadeSamples;
    for (auto& v : voices_) {
        if (v.active && v.chokeGroup == group && !v.choking) {
            v.choking = true;
            v.chokeStep = step;
        }
    }
}

void AudioEngine::chokeStringsAndChucks() noexcept {
    const float fadeSamples = std::max(1.0f, (kChokeFadeMs * 0.001f) * sampleRate_);
    const float step = 1.0f / fadeSamples;
    for (auto& v : voices_) {
        if (v.active && v.chokeGroup >= 0 && v.chokeGroup <= 4 && !v.choking) {
            v.choking = true;
            v.chokeStep = step;
        }
    }
}

void AudioEngine::startVoice(const MonoSample* sample, int targetMidi, float gain, int group, int delaySamples) noexcept {
    Voice* chosen = nullptr;

    // Prefer a free voice slot first so we never hard-cut a ringing string.
    for (int i = 0; i < kMaxVoices; ++i) {
        Voice& candidate = voices_[(voiceCursor_ + i) % kMaxVoices];
        if (!candidate.active) {
            chosen = &candidate;
            voiceCursor_ = (voiceCursor_ + i + 1) % kMaxVoices;
            break;
        }
    }

    // Next prefer the quietest voice that is already fading out.
    if (!chosen) {
        float lowestEnv = 2.0f;
        for (int i = 0; i < kMaxVoices; ++i) {
            Voice& candidate = voices_[i];
            if (candidate.choking && candidate.chokeEnv < lowestEnv) {
                lowestEnv = candidate.chokeEnv;
                chosen = &candidate;
            }
        }
    }

    if (!chosen) {
        chosen = &voices_[voiceCursor_ % kMaxVoices];
        voiceCursor_ = (voiceCursor_ + 1) % kMaxVoices;
    }

    Voice& v = *chosen;
    v.sample = sample;
    v.position = 0.0;
    if (sample->midiNote > 0 && targetMidi > 0) {
        const float semitoneDiff = static_cast<float>(targetMidi - sample->midiNote);
        const float rateRatio = static_cast<float>(sample->sampleRate) / sampleRate_;
        v.pitchRatio = std::pow(2.0, semitoneDiff / 12.0) * rateRatio;
    } else {
        v.pitchRatio = static_cast<double>(sample->sampleRate) / sampleRate_;
    }
    v.gain = gain;
    v.chokeEnv = 1.0f;
    v.chokeStep = 0.0f;
    v.chokeGroup = group;
    v.delaySamples = delaySamples;
    v.choking = false;
    v.active = true;
}

const MonoSample* AudioEngine::findClosestStringSample(int targetMidi) const noexcept {
    if (stringSamples_.empty()) return nullptr;
    const MonoSample* best = &stringSamples_[0];
    int bestDist = std::abs(targetMidi - best->midiNote);
    for (size_t i = 1; i < stringSamples_.size(); ++i) {
        const int dist = std::abs(targetMidi - stringSamples_[i].midiNote);
        if (dist < bestDist) {
            bestDist = dist;
            best = &stringSamples_[i];
        }
    }
    return best;
}

float AudioEngine::nextRandom01() noexcept {
    // Simple xorshift32 (no allocations, deterministic, fast).
    uint32_t x = rngState_;
    x ^= x << 13;
    x ^= x >> 17;
    x ^= x << 5;
    rngState_ = x;
    return static_cast<float>(x & 0x00FFFFFFu) / static_cast<float>(0x01000000u);
}

oboe::DataCallbackResult AudioEngine::onAudioReady(
    oboe::AudioStream* /*audioStream*/,
    void* audioData,
    int32_t numFrames) {

    if (!audioData || numFrames <= 0) {
        return oboe::DataCallbackResult::Continue;
    }

    // 1. Drain lock-free command queue (zero locks, zero allocations).
    drainCommands();

    // 2. Snapshot atomic parameters for this block.
    const float bpm = std::max(60.0f, std::min(180.0f, bpm_.load(std::memory_order_relaxed)));
    const float swing = std::max(0.0f, std::min(0.45f, swing_.load(std::memory_order_relaxed)));
    const float masterGain = masterGain_.load(std::memory_order_relaxed);
    wah_.setAmount(autoWah_.load(std::memory_order_relaxed));
    comp_.setAmount(compressor_.load(std::memory_order_relaxed));
    cabIr_.setMix(cabMix_.load(std::memory_order_relaxed));
    chorusFx_.setMix(chorus_.load(std::memory_order_relaxed));

    const double base16thSamples = (60.0 / bpm) * 0.25 * static_cast<double>(sampleRate_);
    float* out = static_cast<float*>(audioData);

    for (int32_t i = 0; i < numFrames; ++i) {
        // 3. Sample-accurate 16th-note sequencer clock.
        if (playing_) {
            if (samplesUntilNextStep_ <= 0.0) {
                triggerStep(pattern_[currentStep_]);
                currentStepAtomic_.store(currentStep_, std::memory_order_relaxed);

                const bool isOddStep = (currentStep_ & 1) != 0;
                const double swingMult = isOddStep ? (1.0 - swing * 0.5) : (1.0 + swing * 0.5);
                samplesUntilNextStep_ += base16thSamples * swingMult;
                currentStep_ = (currentStep_ + 1) & (kStepsPerBar - 1);
            }
            samplesUntilNextStep_ -= 1.0;
        }

        // 4. Mix active mono voices.
        float mono = 0.0f;
        for (auto& v : voices_) {
            if (!v.active || !v.sample) continue;

            if (v.delaySamples > 0) {
                v.delaySamples--;
                continue;
            }

            const size_t idx0 = static_cast<size_t>(v.position);
            if (idx0 + 1 >= v.sample->data.size()) {
                v.active = false;
                continue;
            }

            const float frac = static_cast<float>(v.position - static_cast<double>(idx0));
            const float s0 = v.sample->data[idx0];
            const float s1 = v.sample->data[idx0 + 1];
            const float sampleVal = s0 + (s1 - s0) * frac;

            mono += sampleVal * v.gain * v.chokeEnv;
            v.position += v.pitchRatio;

            if (v.choking) {
                v.chokeEnv -= v.chokeStep;
                if (v.chokeEnv <= 0.0f) {
                    v.chokeEnv = 0.0f;
                    v.active = false;
                }
            }
        }

        // 5. Funk FX chain: Auto-Wah -> Fast Compressor -> Clean Cab IR -> Stereo Chorus.
        mono = wah_.process(mono);
        mono = comp_.process(mono);
        mono = cabIr_.process(mono);
        float outL = 0.0f, outR = 0.0f;
        chorusFx_.process(mono, outL, outR);

        out[i * 2]     = std::tanh(outL * masterGain);
        out[i * 2 + 1] = std::tanh(outR * masterGain);
    }

    return oboe::DataCallbackResult::Continue;
}

void AudioEngine::onErrorAfterClose(oboe::AudioStream* /*audioStream*/, oboe::Result error) {
    if (error == oboe::Result::ErrorDisconnected && !isStopping_.load(std::memory_order_acquire)) {
        start();
    }
}

} // namespace cowfunk
