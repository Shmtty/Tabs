package io.github.shmtty.tabs.music

/** Note names, chord parsing and transposition. Pure Kotlin so it can be unit tested. */
object Theory {
    val SHARPS = listOf("C", "C#", "D", "D#", "E", "F", "F#", "G", "G#", "A", "A#", "B")
    val FLATS = listOf("C", "Db", "D", "Eb", "E", "F", "Gb", "G", "Ab", "A", "Bb", "B")
    private val NATURAL = mapOf('C' to 0, 'D' to 2, 'E' to 4, 'F' to 5, 'G' to 7, 'A' to 9, 'B' to 11)
    private val ROOT = Regex("^([A-G])([#b♯♭]?)(.*)$")

    val STANDARD_GUITAR = intArrayOf(40, 45, 50, 55, 59, 64)   // E2 A2 D3 G3 B3 E4
    val UKULELE = intArrayOf(67, 60, 64, 69)                    // G4 C4 E4 A4 (re-entrant)

    /** Pitch class (0 = C) of a bare note name like "F#", "Bb", "E". Null if not a note. */
    fun pitchClass(note: String): Int? {
        val m = ROOT.matchEntire(note.trim()) ?: return null
        if (m.groupValues[3].isNotEmpty()) return null
        return mod12(NATURAL.getValue(m.groupValues[1][0]) + accidental(m.groupValues[2]))
    }

    private fun accidental(a: String) = when (a) { "#", "♯" -> 1; "b", "♭" -> -1; else -> 0 }
    private fun mod12(x: Int) = ((x % 12) + 12) % 12

    fun name(pc: Int, flats: Boolean) = (if (flats) FLATS else SHARPS)[mod12(pc)]

    /** Transposes every root in a chord symbol (including a slash bass), keeping its spelling style. */
    fun transpose(chord: String, semis: Int): String {
        if (mod12(semis) == 0) return chord
        val slash = chord.indexOf('/')
        if (slash > 0 && slash < chord.length - 1) {
            val bass = chord.substring(slash + 1)
            if (pitchClass(bass) != null) {
                return transposeRoot(chord.substring(0, slash), semis) + "/" + transposeRoot(bass, semis)
            }
        }
        return transposeRoot(chord, semis)
    }

    private fun transposeRoot(c: String, semis: Int): String {
        val m = ROOT.matchEntire(c) ?: return c
        val pc = NATURAL.getValue(m.groupValues[1][0]) + accidental(m.groupValues[2])
        val target = mod12(pc + semis)
        val name = when (m.groupValues[2]) {
            "b", "♭" -> FLATS[target]
            "#", "♯" -> SHARPS[target]
            else -> PREFERRED[target]   // natural before: use the spelling most charts use
        }
        return name + m.groupValues[3]
    }

    private val PREFERRED = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")

    /** A parsed chord: root, optional slash bass, tones as semitones above the root. */
    data class Chord(
        val symbol: String,
        val root: Int,
        val bass: Int?,
        val intervals: Set<Int>,   // 0..23; extensions sit above the octave
        val optional: Set<Int>,    // tones a small instrument may leave out
    ) {
        val pitchClasses: Set<Int> get() = intervals.map { mod12(root + it) }.toSet() + listOfNotNull(bass)
        val requiredClasses: Set<Int>
            get() = intervals.filter { it !in optional }.map { mod12(root + it) }.toSet() + listOfNotNull(bass)
        val lowest: Int get() = bass ?: root
    }

    /** Parses common chord symbols. Null for anything unreadable (e.g. "N.C."). */
    fun parse(symbol: String): Chord? {
        val raw = symbol.trim()
        var main = raw
        var bass: Int? = null
        val slash = raw.indexOf('/')
        if (slash > 0) {
            val b = pitchClass(raw.substring(slash + 1))
            if (b != null) { bass = b; main = raw.substring(0, slash) }
        }
        val m = ROOT.matchEntire(main) ?: return null
        val root = mod12(NATURAL.getValue(m.groupValues[1][0]) + accidental(m.groupValues[2]))
        var s = m.groupValues[3].replace("(", "").replace(")", "").replace(" ", "").replace(",", "")

        var third: Int? = 4
        var fifth: Int? = 7
        var seventh: Int? = null
        val ext = sortedSetOf<Int>()
        val optional = mutableSetOf<Int>()

        fun eat(vararg p: String): Boolean {
            for (x in p) if (s.startsWith(x)) { s = s.substring(x.length); return true }
            return false
        }
        fun number(): Int? {
            val d = Regex("^(13|11|9|7)").find(s) ?: return null
            s = s.substring(d.value.length)
            return d.value.toInt()
        }
        fun extendTo(n: Int, majorSeventh: Boolean) {
            seventh = if (majorSeventh) 11 else 10
            if (n >= 9) ext += 14
            if (n >= 11) { ext += 17; optional += 14 }
            if (n >= 13) { ext += 21; optional += 17 }
        }

        when {
            eat("m7b5", "min7b5", "-7b5", "ø") -> { third = 3; fifth = 6; seventh = 10 }
            eat("dim7", "°7", "o7") -> { third = 3; fifth = 6; seventh = 9 }
            eat("dim", "°") -> { third = 3; fifth = 6 }
            eat("aug", "+") -> fifth = 8
            eat("mMaj", "mmaj", "minmaj", "mM", "-maj", "mΔ") -> {
                third = 3
                extendTo(number() ?: 7, majorSeventh = true)
            }
            eat("Δ") -> extendTo(number() ?: 7, majorSeventh = true)
            eat("maj", "Maj", "MAJ", "M") -> number()?.let { extendTo(it, majorSeventh = true) }
            eat("min", "mi", "m", "-") -> {
                third = 3
                number()?.let { extendTo(it, majorSeventh = false) }
            }
        }

        // whatever is left: numbers, sus, add and alterations, in any order
        var guard = 0
        while (s.isNotEmpty()) {
            if (guard++ > 12) return null
            when {
                eat("sus2") -> { third = null; ext += 2 }
                eat("sus4", "sus") -> { third = null; ext += 5 }
                eat("add9", "add2") -> ext += 14
                eat("add11", "add4") -> ext += if (third == null) 5 else 17
                eat("add13", "add6") -> ext += 9
                s.startsWith("add") && s.length > 3 && s[3] in "#b+-" -> s = s.substring(3) // "add#5" = "#5"
                eat("b5", "-5") -> fifth = 6
                eat("#5", "+5") -> fifth = 8
                eat("b9", "-9") -> { if (seventh == null) seventh = 10; ext += 13 }
                eat("#9", "+9") -> { if (seventh == null) seventh = 10; ext += 15 }
                eat("#11", "+11") -> { if (seventh == null) seventh = 10; ext += 18 }
                eat("b13", "-13") -> { if (seventh == null) seventh = 10; ext += 20 }
                eat("13") -> extendTo(13, majorSeventh = seventh == 11)
                eat("11") -> extendTo(11, majorSeventh = seventh == 11)
                eat("9") -> extendTo(9, majorSeventh = seventh == 11)
                eat("7") -> if (seventh == null) seventh = 10
                eat("69", "6/9") -> { ext += 9; ext += 14 }
                eat("6") -> ext += 9
                eat("5") -> third = null
                eat("4") -> { third = null; ext += 5 }
                eat("2") -> ext += if (third == null) 2 else 14
                eat("no3") -> third = null
                eat("no5") -> fifth = null
                else -> return null
            }
        }

        val intervals = sortedSetOf(0)
        third?.let { intervals += it }
        fifth?.let { intervals += it }
        seventh?.let { intervals += it }
        intervals += ext
        if (fifth == 7 && intervals.size > 3) optional += 7
        return Chord(raw, root, bass, intervals, optional.filter { it in intervals }.toSet())
    }

    /** Parses a tuning such as "E A D G B E" into MIDI notes, lowest string first. */
    fun tuning(value: String): IntArray? {
        val notes = value.trim().split(Regex("\\s+")).map { pitchClass(it) ?: return null }
        if (notes.size < 4) return null
        val out = IntArray(notes.size)
        notes.forEachIndexed { i, pc ->
            out[i] = if (i == 0) {
                var midi = 36 + pc
                if (midi > 43) midi -= 12
                if (midi < 34) midi += 12
                midi
            } else {
                var midi = out[i - 1] + 1
                while (mod12(midi) != pc) midi++
                midi
            }
        }
        return out
    }
}
