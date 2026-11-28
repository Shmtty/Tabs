package io.github.shmtty.tabs

import io.github.shmtty.tabs.music.Instrument
import io.github.shmtty.tabs.music.Sheet
import io.github.shmtty.tabs.music.Strum
import io.github.shmtty.tabs.music.Theory
import io.github.shmtty.tabs.music.Voicings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MusicTest {
    private fun pcs(symbol: String) = assertNotNull(Theory.parse(symbol), symbol).pitchClasses

    @Test fun parsesCommonChords() {
        assertEquals(setOf(0, 4, 7), pcs("C"))
        assertEquals(setOf(9, 0, 4), pcs("Am"))
        assertEquals(setOf(7, 11, 2, 5), pcs("G7"))
        assertEquals(setOf(5, 9, 0, 4), pcs("Fmaj7"))
        assertEquals(setOf(5, 9, 0, 4), pcs("FM7"))
        assertEquals(setOf(2, 7, 9), pcs("Dsus4"))
        assertEquals(setOf(2, 4, 9), pcs("Dsus2"))
        assertEquals(setOf(11, 2, 5, 9), pcs("Bm7b5"))
        assertEquals(setOf(0, 3, 6, 9), pcs("Cdim7"))
        assertEquals(setOf(0, 4, 8), pcs("Caug"))
        assertEquals(setOf(0, 4, 7, 2), pcs("Cadd9"))
        assertEquals(setOf(9, 1, 4, 7, 11), pcs("A9"))
        assertEquals(setOf(4, 11), pcs("E5"))
        assertEquals(setOf(6, 9, 2), pcs("D/F#"))
        assertEquals(setOf(9, 0, 4, 7), pcs("Am7"))
        assertEquals(setOf(9, 0, 4, 8), pcs("AmMaj7"))
        assertEquals(setOf(4, 8, 11, 2, 7), pcs("E7#9"))
        assertNull(Theory.parse("N.C."))
    }

    @Test fun transposes() {
        assertEquals("D", Theory.transpose("C", 2))
        assertEquals("Bb", Theory.transpose("C", -2))
        assertEquals("Ab", Theory.transpose("Bb", -2))
        assertEquals("F#m7/C#", Theory.transpose("Em7/B", 2))
        assertEquals("Bb", Theory.transpose("A", 1))
        assertEquals("A#", Theory.transpose("G#", 2))
        assertEquals("F#", Theory.transpose("E", 2))
        assertEquals("N.C.", Theory.transpose("N.C.", 3))
    }

    @Test fun parsesTunings() {
        assertEquals(Theory.STANDARD_GUITAR.toList(), Theory.tuning("E A D G B E")!!.toList())
        assertEquals(listOf(38, 45, 50, 55, 59, 64), Theory.tuning("D A D G B E")!!.toList())
        assertEquals(listOf(39, 44, 49, 54, 58, 63), Theory.tuning("Eb Ab Db Gb Bb Eb")!!.toList())
    }

    /** Every hand-written chart shape must actually sound the chord it claims to be. */
    @Test fun chartShapesMatchTheirChords() {
        val roots = Theory.SHARPS + listOf("Db", "Eb", "Gb", "Ab", "Bb")
        val suffixes = listOf("", "m", "7", "m7", "maj7", "sus2", "sus4", "add9", "5")
        for (instrument in listOf(Instrument.Guitar, Instrument.Ukulele)) {
            val strings = if (instrument == Instrument.Guitar) Theory.STANDARD_GUITAR else Theory.UKULELE
            for (r in roots) for (s in suffixes) {
                val chord = Theory.parse(r + s) ?: continue
                val shapes = Voicings.shapes(chord, instrument, null)
                assertTrue(shapes.isNotEmpty(), "$instrument has no shape for $r$s")
                for (shape in shapes) {
                    val sounding = shape.frets.indices.filter { shape.frets[it] >= 0 }
                    val classes = sounding.map { (strings[it] + shape.frets[it]) % 12 }.toSet()
                    assertTrue(chord.pitchClasses.containsAll(classes), "$instrument $r$s ${shape.frets} has a wrong note")
                    assertTrue(classes.containsAll(chord.requiredClasses - if (instrument == Instrument.Ukulele) setOf(chord.root) else emptySet()),
                        "$instrument $r$s ${shape.frets} misses a chord tone")
                    if (instrument == Instrument.Guitar) {
                        val lowest = sounding.minOf { strings[it] + shape.frets[it] } % 12
                        assertEquals(chord.lowest, lowest, "$r$s ${shape.frets} isn't rooted")
                    }
                }
            }
        }
    }

    @Test fun picksFamiliarShapesFirst() {
        fun first(name: String, i: Instrument) =
            Voicings.shapes(Theory.parse(name)!!, i, null).first().frets.joinToString("") { if (it < 0) "x" else it.toString() }
        assertEquals("x32010", first("C", Instrument.Guitar))
        assertEquals("320003", first("G", Instrument.Guitar))
        assertEquals("133211", first("F", Instrument.Guitar))
        assertEquals("0003", first("C", Instrument.Ukulele))
        assertEquals("0232", first("G", Instrument.Ukulele))
        assertEquals("2000", first("Am", Instrument.Ukulele))
        // generated (not in the chart) still lands somewhere playable
        val gen = Voicings.shapes(Theory.parse("C#m7b5")!!, Instrument.Guitar, null).first()
        assertTrue(gen.maxFret - gen.minFret <= 3)
    }

    @Test fun transposingKeepsChordsAligned() {
        val src = "[ch]C[/ch]     [ch]G[/ch]     [ch]Am[/ch]\nla la la la la la la"
        val up = Sheet.render(src, 1)
        val lines = up.text.split('\n')
        assertEquals("C#    Ab    Bbm", lines[0])
        assertEquals(listOf("C#", "Ab", "Bbm"), up.chordNames)
        assertEquals(lines[0].indexOf("Ab"), Sheet.render(src, 0).text.indexOf("G"))
        val down = Sheet.render("[ch]C#m[/ch]  [ch]F#[/ch]", -1)
        assertEquals("Cm   F", down.text)
    }

    @Test fun wrapsChordAndLyricTogether() {
        val src = "[ch]G[/ch]          [ch]D[/ch]             [ch]Em[/ch]\none two three four five six seven eight nine"
        val r = Sheet.render(src, 0, columns = 20)
        val lines = r.text.split('\n')
        assertTrue(lines.all { it.length <= 20 }, lines.toString())
        // every chord still sits over the same word it started over
        val original = Sheet.render(src, 0)
        val origLyric = original.text.split('\n')[1]
        for (c in r.chords) {
            val lineIdx = r.text.substring(0, c.start).count { it == '\n' }
            val col = c.start - (r.text.lastIndexOf('\n', c.start - 1) + 1)
            val lyricLine = lines[lineIdx + 1]
            val origChord = original.chords.first { it.name == c.name }
            assertEquals(origLyric.getOrNull(origChord.start), lyricLine.getOrNull(col), "chord ${c.name} moved")
        }
        assertEquals(listOf("G", "D", "Em"), r.chords.map { it.name })
    }

    @Test fun neverSplitsAWordUnderAChord() {
        // the long chord starts partway into "five" and runs past the wrap point
        val src = "[ch]C[/ch]" + " ".repeat(20) + "[ch]G7sus4[/ch]\none two three four five six"
        val r = Sheet.render(src, 0, columns = 24)
        val words = r.text.split('\n', ' ').filter { it.isNotEmpty() }
        assertTrue("five" in words && "six" in words, r.text)
        assertTrue(r.text.split('\n').all { it.length <= 24 }, r.text)
        assertEquals(listOf("C", "G7sus4"), r.chords.map { it.name })
    }

    @Test fun wrapsTabStaffAsABlock() {
        val staff = listOf("e", "B", "G", "D", "A", "E").joinToString("\n") { "$it|" + "-0-".repeat(12) }
        val r = Sheet.render(staff, 0, columns = 20)
        val lines = r.text.split('\n')
        assertTrue(lines.all { it.length <= 20 })
        assertTrue(lines.filter { it.isNotEmpty() }.all { it[1] == '|' }, "string names repeat on every piece")
        assertEquals(listOf("e|", "B|", "G|", "D|", "A|", "E|"), lines.take(6).map { it.take(2) })
    }

    @Test fun tagsChordsTheAuthorLeftUntagged() {
        val r = Sheet.render("[ch]G[/ch]   G13sus4/E   [ch]D9[/ch]  Em7add#5", 2)
        assertEquals(listOf("A", "A13sus4/F#", "E9", "F#m7add#5"), r.chords.map { it.name })
        // a lyric line next to a chord is not touched
        val lyric = Sheet.render("[ch]G[/ch] Go tell it", 2)
        assertEquals(listOf("A"), lyric.chords.map { it.name })
        assertTrue(lyric.text.endsWith("Go tell it"))
        for (name in listOf("Em7add#5", "G13sus4/E")) {
            assertTrue(Voicings.shapes(Theory.parse(name)!!, Instrument.Guitar, null).isNotEmpty(), name)
        }
    }

    @Test fun marksOnAChordLineKeepItWithItsLyric() {
        for (mark in listOf("x2", "(2x)", "4x", "*", "=", "(Cesura)", "N.C.")) {
            val src = "[ch]G[/ch]          [ch]D[/ch]             [ch]Em[/ch]  $mark\none two three four five six seven eight nine"
            val r = Sheet.render(src, 0, columns = 20)
            val lines = r.text.split('\n')
            // chord line, lyric, chord line, lyric...: no lyric piece without its chords above
            assertTrue(lines[0].startsWith("G") && lines[1].startsWith("one"), "$mark: $lines")
            assertTrue(lines.all { it.length <= 20 }, "$mark: $lines")
            assertEquals(listOf("G", "D", "Em"), r.chords.map { it.name }, mark)
        }
    }

    @Test fun barresOnlyWhenNeeded() {
        fun barre(frets: String) = Voicings.withBarres(frets.map { if (it == 'x') -1 else it.digitToInt() }).barres.isNotEmpty()
        assertTrue(!barre("x02220"), "A uses three fingers")
        assertTrue(!barre("2220"), "ukulele D uses three fingers")
        assertTrue(barre("133211"), "F")
        assertTrue(barre("x24442"), "B")
        assertTrue(barre("4222"), "ukulele Bm")
        val a = Voicings.shapes(Theory.parse("A")!!, Instrument.Guitar, null).first()
        assertEquals(listOf(-1, 0, 2, 2, 2, 0), a.frets)
        assertTrue(a.barres.isEmpty())
        // an old saved A with a barre loses it; a real barre stays
        val oldA = io.github.shmtty.tabs.music.Shape(listOf(-1, 0, 2, 2, 2, 0), listOf(io.github.shmtty.tabs.music.Barre(2, 2, 4)))
        assertTrue(Voicings.withoutNeedlessBarre(oldA).barres.isEmpty())
        val f = Voicings.withBarres(listOf(1, 3, 3, 2, 1, 1))
        assertEquals(f, Voicings.withoutNeedlessBarre(f))
    }

    @Test fun shortLinesAreUntouched() {
        val src = "[ch]C[/ch]  [ch]G[/ch]\nshort line"
        assertEquals(Sheet.render(src, 0).text, Sheet.render(src, 0, columns = 40).text)
    }

    @Test fun spellsKeysAndTheirChords() {
        val k = io.github.shmtty.tabs.music.Keys
        assertEquals(listOf("C", "Dm", "Em", "F", "G", "Am", "Bdim"), k.chords("C"))
        assertEquals(listOf("F#", "G#m", "A#m", "B", "C#", "D#m", "E#dim"), k.chords("F#"))
        assertEquals(listOf("Eb", "Fm", "Gm", "Ab", "Bb", "Cm", "Ddim"), k.chords("Eb"))
        assertEquals(listOf("Am", "Bdim", "C", "Dm", "Em", "F", "G"), k.chords("Am"))
        assertEquals(listOf("Bbm", "Cdim", "Db", "Ebm", "Fm", "Gb", "Ab"), k.chords("Bbm"))
        // every chord on the wheel must be readable and have a guitar and ukulele shape
        for (key in k.MAJORS + k.MINORS) for (c in k.chords(key)) {
            val chord = assertNotNull(Theory.parse(c), c)
            assertTrue(Voicings.shapes(chord, Instrument.Guitar, null).isNotEmpty(), "no guitar shape for $c")
            assertTrue(Voicings.shapes(chord, Instrument.Ukulele, null).isNotEmpty(), "no ukulele shape for $c")
        }
    }

    @Test fun readsChordsTypedAnyWay() {
        val n = io.github.shmtty.tabs.music.ChordQuery::normalize
        val cases = mapOf(
            "A" to "A", "a" to "A", "AM" to "Am", "Am" to "Am", "am" to "Am", "A minor" to "Am", "a min" to "Am",
            "A major" to "A", "A sharp" to "A#", "A#" to "A#", "a #" to "A#", "A flat" to "Ab", "Ab" to "Ab", "AB" to "Ab",
            "a sharp minor" to "A#m", "Bb" to "Bb", "bbm" to "Bbm", "b" to "B", "Bm" to "Bm", "b minor" to "Bm",
            "e flat minor seventh" to "Ebm7", "Eb m7" to "Ebm7", "C major 7" to "Cmaj7", "cmaj7" to "Cmaj7",
            "C maj seven" to "Cmaj7", "G7" to "G7", "g dominant 7" to "G7", "g seven" to "G7",
            "Bdim" to "Bdim", "b diminished" to "Bdim", "b diminished 7" to "Bdim7", "B half diminished" to "Bm7b5",
            "C aug" to "Caug", "c augmented" to "Caug", "C+" to "Caug",
            "Asus" to "Asus4", "A suspended 2" to "Asus2", "asus4" to "Asus4", "c add nine" to "Cadd9", "Cadd9" to "Cadd9",
            "E5" to "E5", "e power chord" to "E5", "D/F#" to "D/F#", "d over f sharp" to "D/F#", "g/b" to "G/B",
            "C slash G" to "C/G", "a minor major 7" to "AmMaj7", "E7#9" to "E7#9", "e 7 sharp 9" to "E7#9",
            "A chord" to "A", "F# minor" to "F#m", "f sharp minor 7" to "F#m7", "D 6" to "D6", "Am7b5" to "Am7b5",
        )
        for ((input, expected) in cases) assertEquals(expected, n(input), "\"$input\"")
        for (junk in listOf("", "hello", "x7", "A banana", "H")) assertNull(n(junk), "\"$junk\"")
    }

    @Test fun cleansTextFromTheSite() {
        val clean = io.github.shmtty.tabs.data.SongSource::cleanText
        assertEquals("don't stop", clean("don�t stop"))
        assertEquals("it’s café & more", clean("it&rsquo;s caf&eacute; &amp; more"))
        assertEquals("Beyoncé's", clean("Beyonc&Eacute;&#039;s".replace("&Eacute;", "&eacute;")))
        assertEquals("plain", clean("plain"))
    }

    @Test fun sectionsBecomeHeadings() {
        val r = Sheet.render("[Verse 1]\n[tab][ch]D[/ch]\nhello[/tab]", 0)
        assertEquals("VERSE 1\nD\nhello", r.text)
        assertEquals(1, r.sections.size)
    }

    @Test fun decodesStrums() {
        val s = Strum("Whole Song", 90, 8, false, listOf(1, 202, 1, 101, 202, 101, 3, 102))
        val d = s.decoded()
        assertEquals(Strum.Stroke.Down, d[0].stroke)
        assertEquals(Strum.Stroke.Hold, d[1].stroke)
        assertEquals(Strum.Stroke.Up, d[3].stroke)
        assertEquals(Strum.Effect.Accent, d[6].effect)
        assertEquals(Strum.Effect.Mute, d[7].effect)
        assertEquals(listOf("1", "&", "2", "&", "3", "&", "4", "&"), (0 until 8).map(s::label))
        val sixteenths = Strum("x", 0, 16, false, List(16) { 1 })
        assertEquals(listOf("1", "", "&", ""), (0 until 4).map(sixteenths::label))
    }
}
