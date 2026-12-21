#!/usr/bin/env python3
"""
Generates a clean single-coil style 16-bit PCM mono WAV sample pack (48 kHz)
for CowFunkGuitar using Karplus-Strong string modeling with pickup comb-filtering
(position 2/4 notch quack), directional down/up muted scratches, and fret slides.

Users can also import real recorded 16-bit mono WAV files directly in the app
using the same filenames to override any or all built-in samples.
"""

import math
import os
import random
import struct
import wave

SAMPLE_RATE = 48000
OUT_DIR = os.path.join(
    os.path.dirname(os.path.dirname(os.path.abspath(__file__))),
    "app", "src", "main", "assets", "samples"
)


def write_wav_mono16(path: str, samples: list[float]) -> None:
    os.makedirs(os.path.dirname(path), exist_ok=True)
    peak = max((abs(s) for s in samples), default=1.0)
    scale = 0.88 / peak if peak > 1e-6 else 1.0
    with wave.open(path, "w") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for s in samples:
            clamped = max(-1.0, min(1.0, s * scale))
            frames.extend(struct.pack("<h", int(clamped * 32767.0)))
        wf.writeframes(frames)


def synth_single_coil_note(midi: int, duration_s: float = 0.95) -> list[float]:
    """Karplus-Strong plucked string with pickup-position comb filtering + pick snap."""
    rng = random.Random(1000 + midi)
    freq = 440.0 * (2.0 ** ((midi - 69) / 12.0))
    period = SAMPLE_RATE / freq
    buf_len = max(4, int(round(period)))
    n = int(SAMPLE_RATE * duration_s)

    # Exciter: band-shaped pick burst with slight stiffness
    ring = [0.0] * buf_len
    lp = 0.0
    for i in range(buf_len):
        noise = rng.uniform(-1.0, 1.0)
        lp = lp + 0.55 * (noise - lp)
        ring[i] = lp

    # Pickup comb delay (simulates bridge+middle single-coil position 2/4 notch)
    pickup_delay = max(1, int(round(buf_len * 0.22)))
    raw = [0.0] * n
    prev = ring[-1]
    decay = 0.9968 - (midi - 50) * 0.00004
    idx = 0
    for i in range(n):
        cur = ring[idx]
        # Low-pass string damping filter
        nxt = decay * (0.54 * cur + 0.46 * prev)
        ring[idx] = nxt
        prev = cur
        idx = (idx + 1) % buf_len
        raw[i] = cur

    # Apply pickup comb filter + crisp pick click transient + gentle tail fade
    out = [0.0] * n
    hp_x = 0.0
    hp_y = 0.0
    for i in range(n):
        t = i / SAMPLE_RATE
        delayed = raw[i - pickup_delay] if i >= pickup_delay else 0.0
        # Position 2/4 hollow quack: blend + slight out-of-phase comb
        sig = raw[i] - 0.52 * delayed
        # Add brief 3 ms pick attack snap
        if t < 0.004:
            sig += rng.uniform(-0.25, 0.25) * math.exp(-t * 950.0)
        # High-pass ~100 Hz to remove DC / mud
        hp_y = 0.986 * (hp_y + sig - hp_x)
        hp_x = sig
        # Smooth end fade
        tail_fade = 1.0 if i < n - 1200 else (n - i) / 1200.0
        out[i] = hp_y * tail_fade
    return out


def synth_chuck(downstroke: bool, seed: int, duration_s: float = 0.085) -> list[float]:
    """Directional muted 4-string scratch (down: warm-to-bright, up: bright-to-warm)."""
    rng = random.Random(seed)
    n = int(SAMPLE_RATE * duration_s)
    out = [0.0] * n

    # 4 staggered damped micro-hits simulating pick raking across 4 muted strings
    freqs = [165.0, 220.0, 293.0, 380.0] if downstroke else [390.0, 305.0, 230.0, 175.0]
    for s_idx, f in enumerate(freqs):
        start = int((s_idx * (0.0045 if downstroke else 0.0038)) * SAMPLE_RATE)
        lp = 0.0
        alpha = (0.28 + 0.14 * s_idx) if downstroke else (0.62 - 0.10 * s_idx)
        for i in range(start, n):
            dt = (i - start) / SAMPLE_RATE
            env = math.exp(-dt * (62.0 if downstroke else 74.0)) * min(1.0, dt / 0.0006)
            if env < 1e-4:
                break
            noise = rng.uniform(-1.0, 1.0)
            lp = lp + alpha * (noise - lp)
            # Combine percussive pick scrape + damped dead-string thump
            body = math.sin(2.0 * math.pi * f * dt) * math.exp(-dt * 95.0) * 0.35
            scrape = (noise - lp) if not downstroke else (0.55 * lp + 0.45 * (noise - lp))
            out[i] += (scrape + body) * env * 0.42
    return out


def synth_slide(seed: int, duration_s: float = 0.16) -> list[float]:
    """Short wound-string fret slide noise triggered probabilistically on chord changes."""
    rng = random.Random(seed)
    n = int(SAMPLE_RATE * duration_s)
    out = [0.0] * n
    bp1 = 0.0
    bp2 = 0.0
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.sin(math.pi * (i / n)) ** 1.3
        noise = rng.uniform(-1.0, 1.0)
        # Sweeping resonant scrape
        alpha = 0.14 + 0.18 * (i / n)
        bp1 = bp1 + alpha * (noise - bp1)
        bp2 = bp2 + 0.05 * (bp1 - bp2)
        out[i] = (bp1 - bp2) * env * 0.55
    return out


def main() -> None:
    os.makedirs(OUT_DIR, exist_ok=True)
    for midi in (50, 53, 56, 59, 62, 65, 68, 71, 74):
        write_wav_mono16(os.path.join(OUT_DIR, f"note_{midi}.wav"), synth_single_coil_note(midi))

    for i in range(4):
        write_wav_mono16(
            os.path.join(OUT_DIR, f"chuck_down_{i}.wav"),
            synth_chuck(downstroke=True, seed=100 + i),
        )
        write_wav_mono16(
            os.path.join(OUT_DIR, f"chuck_up_{i}.wav"),
            synth_chuck(downstroke=False, seed=200 + i),
        )

    for i in range(2):
        write_wav_mono16(
            os.path.join(OUT_DIR, f"slide_{i}.wav"),
            synth_slide(seed=300 + i),
        )

    print(f"Generated {9 + 8 + 2} mono 16-bit WAV files in {OUT_DIR}")


if __name__ == "__main__":
    main()
