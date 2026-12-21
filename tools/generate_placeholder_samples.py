#!/usr/bin/env python3
"""
Generates a minimal 16-bit PCM mono WAV sample pack (48 kHz) for prototyping
the CowFunkGuitar sample-playback engine. Replace these files with real clean
single-coil guitar recordings (minor thirds across the top 4 strings, down/up
muted chucks, and short fret-slide noises) for authentic tone.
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
    with wave.open(path, "w") as wf:
        wf.setnchannels(1)
        wf.setsampwidth(2)
        wf.setframerate(SAMPLE_RATE)
        frames = bytearray()
        for s in samples:
            clamped = max(-1.0, min(1.0, s))
            frames.extend(struct.pack("<h", int(clamped * 32767.0)))
        wf.writeframes(frames)


def synth_note(midi: int, duration_s: float = 0.9) -> list[float]:
    freq = 440.0 * (2.0 ** ((midi - 69) / 12.0))
    n = int(SAMPLE_RATE * duration_s)
    out = []
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.exp(-t * 5.2) * min(1.0, t / 0.002)
        # Bright plucked harmonic blend (placeholder only)
        val = (
            0.55 * math.sin(2.0 * math.pi * freq * t)
            + 0.25 * math.sin(2.0 * math.pi * freq * 2.0 * t) * math.exp(-t * 7.5)
            + 0.14 * math.sin(2.0 * math.pi * freq * 3.0 * t) * math.exp(-t * 10.0)
            + 0.06 * math.sin(2.0 * math.pi * freq * 4.0 * t) * math.exp(-t * 12.0)
        )
        out.append(val * env * 0.7)
    return out


def synth_chuck(bright: bool, seed: int, duration_s: float = 0.09) -> list[float]:
    rng = random.Random(seed)
    n = int(SAMPLE_RATE * duration_s)
    out = []
    lp = 0.0
    alpha = 0.48 if bright else 0.26
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.exp(-t * 48.0) * min(1.0, t / 0.001)
        noise = rng.uniform(-1.0, 1.0)
        lp = lp + alpha * (noise - lp)
        sig = (noise - lp) if bright else lp
        out.append(sig * env * 0.8)
    return out


def synth_slide(seed: int, duration_s: float = 0.18) -> list[float]:
    rng = random.Random(seed)
    n = int(SAMPLE_RATE * duration_s)
    out = []
    lp = 0.0
    for i in range(n):
        t = i / SAMPLE_RATE
        env = math.sin(math.pi * (i / n))
        noise = rng.uniform(-1.0, 1.0)
        lp = lp + 0.12 * (noise - lp)
        out.append(lp * env * 0.45)
    return out


def main() -> None:
    os.makedirs(OUT_DIR, exist_ok=True)
    # Minor-third intervals across the top 4 strings
    for midi in (50, 53, 56, 59, 62, 65, 68, 71, 74):
        write_wav_mono16(os.path.join(OUT_DIR, f"note_{midi}.wav"), synth_note(midi))

    # 4 round-robin downstroke chucks and 4 upstroke chucks
    for i in range(4):
        write_wav_mono16(
            os.path.join(OUT_DIR, f"chuck_down_{i}.wav"),
            synth_chuck(bright=False, seed=100 + i),
        )
        write_wav_mono16(
            os.path.join(OUT_DIR, f"chuck_up_{i}.wav"),
            synth_chuck(bright=True, seed=200 + i),
        )

    # 2 short fret-slide one-shots
    for i in range(2):
        write_wav_mono16(
            os.path.join(OUT_DIR, f"slide_{i}.wav"),
            synth_slide(seed=300 + i),
        )

    print(f"Generated {9 + 8 + 2} mono 16-bit WAV files in {OUT_DIR}")


if __name__ == "__main__":
    main()
