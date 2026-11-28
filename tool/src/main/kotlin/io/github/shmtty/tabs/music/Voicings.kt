package io.github.shmtty.tabs.music

import kotlinx.serialization.Serializable

/** A barre across strings [from]..[to] (low string = 0). */
@Serializable
data class Barre(val fret: Int, val from: Int, val to: Int)

/** A fretted chord shape. [frets] lists the low string first; -1 = muted, 0 = open. */
@Serializable
data class Shape(val frets: List<Int>, val barres: List<Barre> = emptyList()) {
    val fretted get() = frets.filter { it > 0 }
    val minFret get() = fretted.minOrNull() ?: 0
    val maxFret get() = fretted.maxOrNull() ?: 0
}

enum class Instrument(val label: String) { Guitar("GUITAR"), Ukulele("UKULELE"), Piano("PIANO") }

/**
 * Chord shapes for guitar and ukulele: a small hand-checked chart of the shapes people
 * actually learn, then a search over the fretboard for anything else.
 */
object Voicings {
    private val GUITAR_CHART = mapOf(
        "C" to "x32010", "D" to "xx0232", "E" to "022100", "F" to "133211", "G" to "320003",
        "A" to "x02220", "B" to "x24442", "Bb" to "x13331",
        "Cm" to "x35543", "Dm" to "xx0231", "Em" to "022000", "Fm" to "133111", "Gm" to "355333",
        "Am" to "x02210", "Bm" to "x24432",
        "C7" to "x32310", "D7" to "xx0212", "E7" to "020100", "F7" to "131211", "G7" to "320001",
        "A7" to "x02020", "B7" to "x21202",
        "Dm7" to "xx0211", "Em7" to "022030", "Am7" to "x02010", "Bm7" to "x20202",
        "Cmaj7" to "x32000", "Dmaj7" to "xx0222", "Emaj7" to "021100", "Fmaj7" to "xx3210",
        "Gmaj7" to "320002", "Amaj7" to "x02120",
        "Dsus2" to "xx0230", "Dsus4" to "xx0233", "Asus2" to "x02200", "Asus4" to "x02230",
        "Esus4" to "022200", "Cadd9" to "x32033", "E5" to "022xxx", "A5" to "x022xx",
    )

    private val UKULELE_CHART = mapOf(
        "C" to "0003", "C#" to "1114", "D" to "2220", "Eb" to "0331", "E" to "1402", "F" to "2010",
        "F#" to "3121", "G" to "0232", "Ab" to "5343", "A" to "2100", "Bb" to "3211", "B" to "4322",
        "Cm" to "0333", "C#m" to "1104", "Dm" to "2210", "Ebm" to "3321", "Em" to "0432", "Fm" to "1013",
        "F#m" to "2120", "Gm" to "0231", "Abm" to "4342", "Am" to "2000", "Bbm" to "3111", "Bm" to "4222",
        "C7" to "0001", "C#7" to "1112", "D7" to "2223", "Eb7" to "3334", "E7" to "1202", "F7" to "2310",
        "F#7" to "3424", "G7" to "0212", "Ab7" to "1323", "A7" to "0100", "Bb7" to "1211", "B7" to "2322",
        "Cm7" to "3333", "C#m7" to "1102", "Dm7" to "2213", "Ebm7" to "3324", "Em7" to "0202",
        "Fm7" to "1313", "F#m7" to "2424", "Gm7" to "0211", "Abm7" to "1322", "Am7" to "0000",
        "Bbm7" to "1111", "Bm7" to "2222",
        "Cmaj7" to "0002", "C#maj7" to "1113", "Dmaj7" to "2224", "Ebmaj7" to "3335", "Emaj7" to "1302",
        "Fmaj7" to "5500", "Gmaj7" to "0222", "Abmaj7" to "1333", "Amaj7" to "1100", "Bbmaj7" to "3210",
        "Bmaj7" to "4321",
    )

    /** Enharmonic spelling used by the charts (sharps for C#/F#, flats elsewhere). */
    private fun chartKey(chord: Theory.Chord, suffix: String): String {
        val names = listOf("C", "C#", "D", "Eb", "E", "F", "F#", "G", "Ab", "A", "Bb", "B")
        return names[chord.root] + suffix
    }

    private fun suffixOf(symbol: String): String {
        val m = Regex("^[A-G][#b]?(.*)$").matchEntire(symbol.substringBefore('/')) ?: return symbol
        return when (val s = m.groupValues[1]) {
            "M", "maj", "" -> ""
            "min", "-" -> "m"
            "M7", "Maj7", "Δ7" -> "maj7"
            "min7", "-7" -> "m7"
            else -> s
        }
    }

    fun shapes(chord: Theory.Chord, instrument: Instrument, tuning: IntArray?, limit: Int = 3): List<Shape> {
        val strings = when (instrument) {
            Instrument.Ukulele -> Theory.UKULELE
            else -> tuning?.takeIf { it.size == 6 } ?: Theory.STANDARD_GUITAR
        }
        val out = mutableListOf<Shape>()
        val standard = instrument == Instrument.Ukulele || strings.contentEquals(Theory.STANDARD_GUITAR)
        if (standard && chord.bass == null) {
            val chart = if (instrument == Instrument.Ukulele) UKULELE_CHART else GUITAR_CHART
            chart[chartKey(chord, suffixOf(chord.symbol))]?.let { out += withBarres(parseChart(it)) }
        }
        for (s in search(chord, strings, allowMutes = instrument != Instrument.Ukulele)) {
            if (out.size >= limit) break
            if (out.none { it.frets == s.frets }) out += s
        }
        return out
    }

    fun parseChart(s: String): List<Int> = s.map { if (it == 'x') -1 else it.digitToInt() }

    /** Shapes sorted best first. */
    fun search(chord: Theory.Chord, strings: IntArray, allowMutes: Boolean): List<Shape> {
        val pcs = chord.pitchClasses
        var required = chord.requiredClasses
        if (required.size > strings.size) required = required - chord.root
        val n = strings.size
        val candidates = Array(n) { s ->
            buildList {
                if (allowMutes) add(-1)
                for (f in 0..14) if ((strings[s] + f) % 12 in pcs) add(f)
            }
        }
        val results = mutableListOf<Pair<Double, List<Int>>>()
        val cur = IntArray(n)

        fun evaluate() {
            val frets = cur.toList()
            val sounding = frets.indices.filter { frets[it] >= 0 }
            if (allowMutes) {
                // sounding strings must be next to each other; at most two muted bass strings.
                // Power chords may also mute the treble strings.
                val power = chord.intervals.size <= 2
                val firstSounding = sounding.firstOrNull() ?: return
                if (firstSounding > 2) return
                if (sounding.last() - firstSounding + 1 != sounding.size) return
                if (!power && sounding.last() != n - 1) return
                if (sounding.size < if (power) 2 else 4) return
            }
            val fretted = frets.filter { it > 0 }
            val lo = fretted.minOrNull() ?: 0
            val hi = fretted.maxOrNull() ?: 0
            if (hi - lo > 3) return
            val notes = sounding.map { strings[it] + frets[it] }
            val classes = notes.map { it % 12 }.toSet()
            if (!classes.containsAll(required)) return
            if (allowMutes && notes.min() % 12 != chord.lowest) return
            val fingers = fingerCount(frets)
            if (fingers > 4) return
            var score = hi * 1.0 + fingers * 0.5
            score += (n - sounding.size) * 1.5
            if (frets.any { it == 0 } && hi >= 4) score += 1.5
            if (chord.root !in classes) score += 2.0
            if (chord.pitchClasses.any { it !in classes }) score += 0.6
            results += score to frets
        }

        fun walk(s: Int) {
            if (s == n) { evaluate(); return }
            for (f in candidates[s]) {
                cur[s] = f
                // early span check
                val fretted = (0..s).map { cur[it] }.filter { it > 0 }
                if (fretted.isNotEmpty() && fretted.max() - fretted.min() > 3) continue
                walk(s + 1)
            }
        }
        walk(0)
        return results.sortedBy { it.first }.map { withBarres(it.second) }
    }

    private fun fingerCount(frets: List<Int>): Int {
        val fretted = frets.filter { it > 0 }
        if (fretted.isEmpty()) return 0
        val lo = fretted.min()
        val atLo = fretted.count { it == lo }
        return if (atLo >= 2 && barreSpan(frets, lo) != null) 1 + fretted.count { it > lo } else fretted.size
    }

    /** Strings a single finger can hold down at [fret]: from first to last use, nothing lower between. */
    private fun barreSpan(frets: List<Int>, fret: Int): IntRange? {
        val first = frets.indexOfFirst { it == fret }
        val last = frets.indexOfLast { it == fret }
        if (first < 0 || first == last) return null
        for (i in first..last) if (frets[i] < fret) return null
        return first..last
    }

    /** Drops a barre when every fretted note sits on its fret and four fingers or fewer would do. */
    fun withoutNeedlessBarre(shape: Shape): Shape {
        val fretted = shape.frets.filter { it > 0 }
        val needless = shape.barres.size == 1 && fretted.size <= 4 && fretted.all { it == shape.barres[0].fret }
        return if (needless) shape.copy(barres = emptyList()) else shape
    }

    fun withBarres(frets: List<Int>): Shape {
        val fretted = frets.filter { it > 0 }
        if (fretted.isEmpty()) return Shape(frets)
        val lo = fretted.min()
        val span = barreSpan(frets, lo)
        // only when it's needed: more than four notes to fret, or other fingers busy above it.
        // Three notes on one fret and nothing else (A = x02220) is played with three fingers.
        val useBarre = span != null && (fretted.size > 4 || (frets.count { it == lo } >= 3 && fretted.any { it > lo }))
        return Shape(frets, if (useBarre) listOf(Barre(lo, span!!.first, span.last)) else emptyList())
    }
}
