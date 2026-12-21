package com.cowfunk.guitar.model

enum class StepType(val id: Int, val symbol: String, val label: String) {
    REST(0, ".", "Rest"),
    DOWN_STRUM(1, "D", "Down"),
    UP_STRUM(2, "U", "Up"),
    DOWN_CHUCK(3, "x", "Chuck D"),
    UP_CHUCK(4, "^", "Chuck U");

    fun next(): StepType {
        val all = entries
        return all[(ordinal + 1) % all.size]
    }
}

data class GrooveStep(
    val type: StepType,
    val velocity: Float = 0.8f
)

data class FunkChord(
    val name: String,
    val notes: IntArray // MIDI notes for top 4 strings: D, G, B, high E
)

enum class ChordQuality(val suffix: String, val intervalsFromD: IntArray) {
    M7("m7", intArrayOf(0, 3, 7, 10)),
    DOM9("9", intArrayOf(0, 4, 10, 14)),
    DOM13("13", intArrayOf(0, 4, 10, 21)),
    SUS4("7sus4", intArrayOf(0, 5, 7, 10))
}

object FunkChordMapper {
    // Tight top-4-string funk voicings around frets 5–9 (no blocky piano triads).
    fun buildChord(rootName: String, rootMidiOnD: Int, quality: ChordQuality): FunkChord {
        val notes = IntArray(4) { idx ->
            var n = rootMidiOnD + quality.intervalsFromD[idx]
            // Keep voicing compact on top 4 strings (MIDI 50..76).
            while (n > 74) n -= 12
            while (n < 50) n += 12
            n
        }
        notes.sort()
        return FunkChord(name = "$rootName${quality.suffix}", notes = notes)
    }

    private val noteNames = arrayOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")

    // Detects a funk chord quality from held MIDI notes (single key -> m7, multi-key -> m7/9/13/7sus4)
    // and maps it to a compact top-4-string voicing.
    fun fromMidiNotes(heldNotes: Set<Int>): FunkChord? {
        if (heldNotes.isEmpty()) return null
        val sorted = heldNotes.sorted()
        val root = sorted.first()
        val rootPc = ((root % 12) + 12) % 12
        val intervals = sorted.map { ((it - root) % 12 + 12) % 12 }.toSet()

        val quality = when {
            3 in intervals -> ChordQuality.M7
            5 in intervals && 4 !in intervals -> ChordQuality.SUS4
            9 in intervals -> ChordQuality.DOM13
            4 in intervals -> ChordQuality.DOM9
            else -> ChordQuality.M7
        }

        // Place root on D string region (MIDI 50..61) for tight neck-position voicings.
        val rootOnD = 50 + ((rootPc - 2 + 12) % 12)
        return buildChord(noteNames[rootPc], rootOnD, quality)
    }

    val defaultPads: List<FunkChord> = listOf(
        buildChord("E", 52, ChordQuality.M7),
        buildChord("A", 57, ChordQuality.DOM13),
        buildChord("B", 59, ChordQuality.M7),
        buildChord("D", 50, ChordQuality.DOM9),
        buildChord("G", 55, ChordQuality.DOM13),
        buildChord("E", 52, ChordQuality.DOM9),
        buildChord("A", 57, ChordQuality.SUS4),
        buildChord("C#", 61, ChordQuality.M7)
    )

    val grooves: Map<String, List<GrooveStep>> = mapOf(
        "Classic 16th" to listOf(
            GrooveStep(StepType.DOWN_STRUM, 1.0f),
            GrooveStep(StepType.REST, 0.0f),
            GrooveStep(StepType.DOWN_CHUCK, 0.65f),
            GrooveStep(StepType.UP_STRUM, 0.80f),
            GrooveStep(StepType.DOWN_CHUCK, 0.70f),
            GrooveStep(StepType.REST, 0.0f),
            GrooveStep(StepType.DOWN_STRUM, 0.90f),
            GrooveStep(StepType.UP_CHUCK, 0.60f),
            GrooveStep(StepType.DOWN_STRUM, 0.95f),
            GrooveStep(StepType.REST, 0.0f),
            GrooveStep(StepType.DOWN_CHUCK, 0.70f),
            GrooveStep(StepType.UP_STRUM, 0.85f),
            GrooveStep(StepType.DOWN_CHUCK, 0.75f),
            GrooveStep(StepType.REST, 0.0f),
            GrooveStep(StepType.DOWN_STRUM, 0.90f),
            GrooveStep(StepType.UP_STRUM, 0.70f)
        ),
        "Chank Pocket" to listOf(
            GrooveStep(StepType.DOWN_STRUM, 1.0f),
            GrooveStep(StepType.UP_CHUCK, 0.55f),
            GrooveStep(StepType.DOWN_CHUCK, 0.65f),
            GrooveStep(StepType.UP_CHUCK, 0.55f),
            GrooveStep(StepType.DOWN_STRUM, 0.90f),
            GrooveStep(StepType.REST, 0.0f),
            GrooveStep(StepType.DOWN_CHUCK, 0.70f),
            GrooveStep(StepType.UP_STRUM, 0.85f),
            GrooveStep(StepType.DOWN_CHUCK, 0.70f),
            GrooveStep(StepType.UP_CHUCK, 0.55f),
            GrooveStep(StepType.DOWN_STRUM, 0.95f),
            GrooveStep(StepType.REST, 0.0f),
            GrooveStep(StepType.DOWN_CHUCK, 0.75f),
            GrooveStep(StepType.UP_STRUM, 0.75f),
            GrooveStep(StepType.DOWN_CHUCK, 0.65f),
            GrooveStep(StepType.UP_STRUM, 0.80f)
        ),
        "Syncopated" to listOf(
            GrooveStep(StepType.DOWN_STRUM, 1.0f),
            GrooveStep(StepType.REST, 0.0f),
            GrooveStep(StepType.REST, 0.0f),
            GrooveStep(StepType.UP_STRUM, 0.85f),
            GrooveStep(StepType.DOWN_CHUCK, 0.70f),
            GrooveStep(StepType.REST, 0.0f),
            GrooveStep(StepType.DOWN_STRUM, 0.92f),
            GrooveStep(StepType.UP_STRUM, 0.70f),
            GrooveStep(StepType.REST, 0.0f),
            GrooveStep(StepType.UP_CHUCK, 0.60f),
            GrooveStep(StepType.DOWN_STRUM, 0.95f),
            GrooveStep(StepType.REST, 0.0f),
            GrooveStep(StepType.DOWN_CHUCK, 0.75f),
            GrooveStep(StepType.UP_STRUM, 0.85f),
            GrooveStep(StepType.DOWN_CHUCK, 0.70f),
            GrooveStep(StepType.REST, 0.0f)
        )
    )
}
