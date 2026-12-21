#pragma once

#include <algorithm>
#include <cmath>
#include <cstdint>

namespace cowfunk {

// All DSP runs strictly without heap allocations or locks inside the audio callback.
class EnvelopeAutoWah {
public:
    void setSampleRate(float sr) noexcept {
        sampleRate_ = sr > 1000.0f ? sr : 48000.0f;
        updateCoeffs();
    }

    void setAmount(float amount) noexcept { amount_ = clamp(amount, 0.0f, 1.0f); }

    void reset() noexcept {
        env_ = 0.0f;
        x1_ = x2_ = y1_ = y2_ = 0.0f;
    }

    float process(float x) noexcept {
        if (amount_ <= 0.001f) {
            if (env_ > 0.0f || y1_ != 0.0f || y2_ != 0.0f) reset();
            return x;
        }

        const float absX = std::fabs(x);
        env_ += (absX > env_ ? attackCoeff_ : releaseCoeff_) * (absX - env_);

        const float minFreq = 320.0f;
        const float maxFreq = std::min(2400.0f, sampleRate_ * 0.42f);
        const float cutoff = clamp(minFreq + (env_ * 5.5f * amount_) * (maxFreq - minFreq),
                                   minFreq, maxFreq);
        const float q = 3.2f;

        const float w0 = 2.0f * kPi * cutoff / sampleRate_;
        const float cosW0 = std::cos(w0);
        const float sinW0 = std::sin(w0);
        const float alpha = sinW0 / (2.0f * q);

        const float b0 = alpha;
        const float b1 = 0.0f;
        const float b2 = -alpha;
        const float a0 = 1.0f + alpha;
        const float a1 = -2.0f * cosW0;
        const float a2 = 1.0f - alpha;

        const float invA0 = 1.0f / a0;
        float bp = (b0 * x + b1 * x1_ + b2 * x2_ - a1 * y1_ - a2 * y2_) * invA0;
        if (std::fabs(bp) < 1e-20f) bp = 0.0f;

        x2_ = x1_; x1_ = x;
        y2_ = y1_; y1_ = bp;

        const float wet = bp * 2.2f;
        return x * (1.0f - amount_) + wet * amount_;
    }

private:
    static constexpr float kPi = 3.14159265358979323846f;
    static float clamp(float v, float lo, float hi) noexcept {
        return v < lo ? lo : (v > hi ? hi : v);
    }
    void updateCoeffs() noexcept {
        attackCoeff_ = 1.0f - std::exp(-1.0f / (sampleRate_ * 0.0014f));
        releaseCoeff_ = 1.0f - std::exp(-1.0f / (sampleRate_ * 0.026f));
    }

    float sampleRate_ = 48000.0f;
    float attackCoeff_ = 0.015f;
    float releaseCoeff_ = 0.0008f;
    float amount_ = 0.0f;
    float env_ = 0.0f;
    float x1_ = 0.0f, x2_ = 0.0f;
    float y1_ = 0.0f, y2_ = 0.0f;
};

class FastCompressor {
public:
    void setSampleRate(float sr) noexcept {
        sampleRate_ = sr > 1000.0f ? sr : 48000.0f;
        attackCoeff_ = 1.0f - std::exp(-1.0f / (sampleRate_ * 0.00025f));
        releaseCoeff_ = 1.0f - std::exp(-1.0f / (sampleRate_ * 0.014f));
    }

    void setAmount(float amount) noexcept { amount_ = clamp(amount, 0.0f, 1.0f); }

    void reset() noexcept { env_ = 0.0f; }

    float process(float x) noexcept {
        if (amount_ <= 0.001f) return x;
        const float absX = std::fabs(x);
        const float coeff = (absX > env_) ? attackCoeff_ : releaseCoeff_;
        env_ += coeff * (absX - env_);
        if (env_ < 1e-20f) env_ = 0.0f;

        const float threshold = 0.25f - amount_ * 0.15f;
        const float ratio = 1.0f + amount_ * 5.0f;
        float gain = 1.0f;
        if (env_ > threshold) {
            const float target = threshold + (env_ - threshold) / ratio;
            gain = target / (env_ + 1e-6f);
        }
        const float makeup = 1.0f + amount_ * 0.65f;
        return x * gain * makeup;
    }

private:
    static float clamp(float v, float lo, float hi) noexcept {
        return v < lo ? lo : (v > hi ? hi : v);
    }
    float sampleRate_ = 48000.0f;
    float attackCoeff_ = 0.08f;
    float releaseCoeff_ = 0.0015f;
    float amount_ = 0.3f;
    float env_ = 0.0f;
};

class StereoChorus {
public:
    void setSampleRate(float sr) noexcept { sampleRate_ = sr > 1000.0f ? sr : 48000.0f; }
    void setMix(float mix) noexcept { mix_ = mix < 0.0f ? 0.0f : (mix > 1.0f ? 1.0f : mix); }

    void reset() noexcept {
        for (int i = 0; i < kBufSize; ++i) buffer_[i] = 0.0f;
        writeIdx_ = 0;
        phase_ = 0.0f;
    }

    void process(float monoIn, float& outL, float& outR) noexcept {
        buffer_[writeIdx_] = monoIn;
        const float baseDelay = sampleRate_ * 0.012f; // 12 ms
        const float depth = sampleRate_ * 0.004f;     // +/- 4 ms

        const float lfoL = std::sin(phase_);
        const float lfoR = std::cos(phase_);
        phase_ += 2.0f * kPi * 1.15f / sampleRate_;
        if (phase_ >= 2.0f * kPi) phase_ -= 2.0f * kPi;

        const float wetL = readInterpolated(baseDelay + depth * lfoL);
        const float wetR = readInterpolated(baseDelay + depth * lfoR);

        writeIdx_ = (writeIdx_ + 1) & (kBufSize - 1);

        const float dry = monoIn * (1.0f - mix_ * 0.45f);
        outL = dry + wetL * mix_ * 0.6f;
        outR = dry + wetR * mix_ * 0.6f;
    }

private:
    float readInterpolated(float delaySamples) const noexcept {
        const float maxDelay = static_cast<float>(kBufSize - 2);
        if (delaySamples < 1.0f) delaySamples = 1.0f;
        if (delaySamples > maxDelay) delaySamples = maxDelay;
        float readPos = static_cast<float>(writeIdx_) - delaySamples;
        while (readPos < 0.0f) readPos += static_cast<float>(kBufSize);
        const int idx0 = static_cast<int>(readPos) & (kBufSize - 1);
        const int idx1 = (idx0 + 1) & (kBufSize - 1);
        const float frac = readPos - std::floor(readPos);
        return buffer_[idx0] * (1.0f - frac) + buffer_[idx1] * frac;
    }

    static constexpr float kPi = 3.14159265358979323846f;
    static constexpr int kBufSize = 2048; // ~42 ms at 48 kHz
    float buffer_[kBufSize]{};
    int writeIdx_ = 0;
    float phase_ = 0.0f;
    float sampleRate_ = 48000.0f;
    float mix_ = 0.25f;
};

// Short 64-tap clean 1x12 guitar cabinet impulse response (allocation-free FIR convolution).
// Shapes bright single-coil DI into a tight funk clean amp cabinet (HP ~100 Hz, body ~240 Hz,
// presence ~2.4 kHz, speaker rolloff ~5.2 kHz).
class CleanCabIR {
public:
    CleanCabIR() noexcept { buildImpulse(48000.0f); }

    void setSampleRate(float sr) noexcept {
        sampleRate_ = sr > 8000.0f ? sr : 48000.0f;
        buildImpulse(sampleRate_);
    }

    void setMix(float mix) noexcept {
        mix_ = mix < 0.0f ? 0.0f : (mix > 1.0f ? 1.0f : mix);
    }

    void reset() noexcept {
        for (int i = 0; i < kTaps; ++i) history_[i] = 0.0f;
        writeIdx_ = 0;
    }

    float process(float x) noexcept {
        if (mix_ <= 0.001f) return x;

        history_[writeIdx_] = x;
        float acc = 0.0f;
        int idx = writeIdx_;
        for (int k = 0; k < kTaps; ++k) {
            acc += ir_[k] * history_[idx];
            idx = (idx - 1) & (kTaps - 1);
        }
        writeIdx_ = (writeIdx_ + 1) & (kTaps - 1);

        return x * (1.0f - mix_) + acc * mix_;
    }

private:
    static constexpr float kPi = 3.14159265358979323846f;
    static constexpr int kTaps = 64; // Power of two for fast bitmask wrap (~1.33 ms at 48 kHz)

    void buildImpulse(float sr) noexcept {
        // Synthesize a minimum-ish phase windowed bandpass + speaker resonance kernel.
        // Center around tap 8 for low latency (~0.17 ms group delay).
        const float fLow = 110.0f / sr;
        const float fHigh = std::min(5200.0f, sr * 0.42f) / sr;
        const float fMid = 2300.0f / sr;
        const int center = 8;

        float energy = 0.0f;
        for (int n = 0; n < kTaps; ++n) {
            const float m = static_cast<float>(n - center);
            // Windowed sinc bandpass (fLow .. fHigh)
            const float sincHi = (m == 0.0f) ? (2.0f * fHigh) : (std::sin(2.0f * kPi * fHigh * m) / (kPi * m));
            const float sincLo = (m == 0.0f) ? (2.0f * fLow)  : (std::sin(2.0f * kPi * fLow * m)  / (kPi * m));
            float h = sincHi - sincLo;

            // Add subtle speaker cone presence resonance around 2.3 kHz for funk sparkle
            if (n >= center) {
                const float t = static_cast<float>(n - center);
                h += 0.09f * std::exp(-t * 0.14f) * std::cos(2.0f * kPi * fMid * t);
            }

            // Asymmetric Hann-like decay window
            const float w = 0.5f * (1.0f - std::cos(2.0f * kPi * static_cast<float>(n) / static_cast<float>(kTaps - 1)));
            ir_[n] = h * w;
            energy += ir_[n] * ir_[n];
        }

        const float norm = (energy > 1e-8f) ? (1.0f / std::sqrt(energy)) : 1.0f;
        for (int n = 0; n < kTaps; ++n) {
            ir_[n] *= norm * 0.92f;
        }
    }

    float ir_[kTaps]{};
    float history_[kTaps]{};
    int writeIdx_ = 0;
    float sampleRate_ = 48000.0f;
    float mix_ = 0.65f;
};

} // namespace cowfunk
