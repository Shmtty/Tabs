package io.github.shmtty.tabs.music

/** Keys around the circle of fifths and the chords that belong to each. */
object Keys {
    /** Clockwise from the top: major keys, and the relative minor of each. */
    val MAJORS = listOf("C", "G", "D", "A", "E", "B", "F#", "Db", "Ab", "Eb", "Bb", "F")
    val MINORS = listOf("Am", "Em", "Bm", "F#m", "C#m", "G#m", "D#m", "Bbm", "Fm", "Cm", "Gm", "Dm")

    private val LETTERS = "CDEFGAB"
    private val NATURAL = intArrayOf(0, 2, 4, 5, 7, 9, 11)
    private val MAJOR_STEPS = intArrayOf(0, 2, 4, 5, 7, 9, 11)
    private val MINOR_STEPS = intArrayOf(0, 2, 3, 5, 7, 8, 10)
    private val MAJOR_QUALITIES = listOf("", "m", "m", "", "", "m", "dim")
    private val MINOR_QUALITIES = listOf("m", "dim", "", "m", "m", "", "")

    /** The seven notes of a key, spelled with one of each letter (so F# major has E#, not F). */
    fun scale(key: String): List<String> {
        val minor = key.endsWith("m")
        val tonic = key.removeSuffix("m")
        val tonicPc = Theory.pitchClass(tonic) ?: return emptyList()
        val letter = LETTERS.indexOf(tonic[0])
        val steps = if (minor) MINOR_STEPS else MAJOR_STEPS
        return (0 until 7).map { i ->
            val l = (letter + i) % 7
            val target = (tonicPc + steps[i]) % 12
            val diff = ((target - NATURAL[l]) % 12 + 18) % 12 - 6 // -6..5, really -2..2
            LETTERS[l] + when (diff) { -2 -> "bb"; -1 -> "b"; 1 -> "#"; 2 -> "##"; else -> "" }
        }
    }

    /** The seven triads built on the key's notes: I ii iii IV V vi vii° (or i ii° III iv v VI VII). */
    fun chords(key: String): List<String> {
        val qualities = if (key.endsWith("m")) MINOR_QUALITIES else MAJOR_QUALITIES
        return scale(key).mapIndexed { i, note -> note + qualities[i] }
    }

    /** "G major" / "E minor" */
    fun title(key: String) = if (key.endsWith("m")) "${key.removeSuffix("m")} minor" else "$key major"
}
