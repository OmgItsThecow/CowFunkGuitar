# Built-in Guitar Sample Licensing

## String Note Samples (`note_50.wav` – `note_74.wav`)
- **Source**: FreePats `electric-guitar-FSBS-clean` (`samples/bridge/`)
  https://github.com/freepats/electric-guitar-FSBS-clean
- **Instrument**: Real Fender electric guitar (bridge pickup, clean).
- **License**: **CC0 1.0 Universal (Public Domain Dedication)** — free for commercial and non-commercial use, modification, and redistribution with no copyright restrictions or attribution required.
- **Processing**: Trimmed leading silence, resampled to 48 kHz mono 16-bit PCM, shifted by at most +1 semitone to match `SamplePackManager` root notes (`50, 53, 56, 59, 62, 65, 68, 71, 74`), trimmed to 2.2 s with a 0.25 s fade-out, and loudness-normalized (`-16 LUFS`, `-1.0 dBTP`).

## Muted Chucks & Fret Slides (`chuck_*.wav`, `slide_*.wav`)
- Generated procedurally via `tools/generate_placeholder_samples.py`.
