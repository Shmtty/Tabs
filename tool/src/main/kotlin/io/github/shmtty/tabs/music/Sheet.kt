package io.github.shmtty.tabs.music

/**
 * Turns markup like `[ch]Am[/ch]` / `[tab]…[/tab]` into plain monospace text plus chord
 * positions. Transposing keeps later chords in their original columns, so they stay over
 * the right syllable. Lines longer than the screen are wrapped without breaking that:
 * a chord line and the lyric under it break at the same column, and tab staffs break
 * as a block with the string names repeated.
 */
object Sheet {
    data class ChordMark(val start: Int, val end: Int, val name: String)

    data class Rendered(
        val text: String,
        val chords: List<ChordMark>,        // offsets into [text]
        val sections: List<IntRange>,       // "[Chorus]" style headings, offsets into [text]
        val chordNames: List<String>,       // distinct, in order of first appearance
    )

    /** One line of output; chord ranges are relative to the line. */
    private data class Line(val text: String, val chords: List<ChordMark> = emptyList(), val section: Boolean = false) {
        val isChordLine: Boolean
            get() = chords.isNotEmpty() && run {
                val b = StringBuilder(text)
                chords.forEach { for (i in it.start until minOf(it.end, b.length)) b.setCharAt(i, ' ') }
                b.split(' ').all { it.isEmpty() || isMark(it) }
            }
        val isStaff: Boolean get() = STAFF.containsMatchIn(text)

        fun cut(from: Int, to: Int, prefix: String = ""): Line {
            val a = from.coerceIn(0, text.length)
            val z = to.coerceIn(a, text.length)
            val shift = prefix.length - a
            val inside = chords.filter { it.start >= a && it.end <= z }
                .map { ChordMark(it.start + shift, it.end + shift, it.name) }
            return Line(prefix + text.substring(a, z), inside, section)
        }
    }

    private val CH = Regex("\\[ch](.*?)\\[/ch]")
    private val SECTION = Regex("^\\s*\\[([^\\[\\]]{1,40})]\\s*$")
    private val STAFF = Regex("^\\s*[A-Ga-g][#b]?\\s*\\|")
    private val TOKEN = Regex("\\S+")

    // what authors put on a chord line besides chords: "x2", "(2x)", "*", "=", "|", "(Cesura)", "N.C."
    private val REPEAT = Regex("^\\(?[x×]?\\d{1,2}[x×]?\\)?$", RegexOption.IGNORE_CASE)
    private val SYMBOLS = Regex("^[^\\p{L}\\p{N}]+$")
    private val NOTE = Regex("^\\([^()]{1,20}\\)$")
    private val NO_CHORD = Regex("^\\(?N\\.?C\\.?\\)?$")
    private val LOOSE_CHORD = Regex("^[A-G][#b♯♭]?\\S*$")

    private fun isMark(t: String) =
        REPEAT.matches(t) || SYMBOLS.matches(t) || NOTE.matches(t) || NO_CHORD.matches(t)

    /** A chord the author typed without [ch] tags, like "G13sus4/E". */
    private fun isLooseChord(t: String) = LOOSE_CHORD.matches(t) && Theory.parse(t) != null

    /**
     * On a line that already has tagged chords, tag the ones the author left untagged, as long
     * as everything else on the line is a chord or a mark. Lyric lines are left alone.
     */
    private fun tagLooseChords(line: String): String {
        if (!line.contains("[ch]")) return line
        val tokens = CH.split(line).flatMap { g -> TOKEN.findAll(g).map { it.value }.toList() }
        if (tokens.none { isLooseChord(it) } || !tokens.all { isMark(it) || isLooseChord(it) }) return line
        val out = StringBuilder()
        fun gap(g: String) {
            out.append(TOKEN.replace(g) { if (isLooseChord(it.value)) "[ch]${it.value}[/ch]" else it.value })
        }
        var last = 0
        for (m in CH.findAll(line)) {
            gap(line.substring(last, m.range.first))
            out.append(m.value)
            last = m.range.last + 1
        }
        gap(line.substring(last))
        return out.toString()
    }

    /** [columns] = characters that fit on screen; 0 means never wrap. */
    fun render(content: String, semis: Int, columns: Int = 0): Rendered {
        val src = content.replace("\r\n", "\n").replace('\r', '\n')
            .replace("[tab]", "").replace("[/tab]", "")
        val names = LinkedHashSet<String>()
        val lines = src.split('\n').map { parseLine(it, semis, names) }.toMutableList()
        while (lines.isNotEmpty() && lines.last().text.isBlank()) lines.removeAt(lines.lastIndex)

        val wrapped = if (columns > 8) wrap(lines, columns) else lines

        val out = StringBuilder()
        val chords = mutableListOf<ChordMark>()
        val sections = mutableListOf<IntRange>()
        wrapped.forEachIndexed { i, l ->
            val base = out.length
            out.append(l.text)
            l.chords.forEach { chords += ChordMark(base + it.start, base + it.end, it.name) }
            if (l.section) sections += base until out.length
            if (i < wrapped.lastIndex) out.append('\n')
        }
        return Rendered(out.toString(), chords, sections, names.toList())
    }

    private fun parseLine(rawLine: String, semis: Int, names: MutableSet<String>): Line {
        val line = tagLooseChords(rawLine)
        val section = SECTION.matchEntire(line)
        if (section != null && !line.contains("[ch]")) {
            return Line(section.groupValues[1].trim().uppercase(), section = true)
        }
        val out = StringBuilder()
        val chords = mutableListOf<ChordMark>()
        var last = 0
        var shift = 0 // >0: ahead of the original columns, <0: behind
        for (m in CH.findAll(line)) {
            shift = appendGap(out, line.substring(last, m.range.first), shift)
            val orig = m.groupValues[1]
            val name = Theory.transpose(orig, semis)
            shift += name.length - orig.length
            val start = out.length
            out.append(name)
            chords += ChordMark(start, out.length, name)
            if (name.isNotBlank()) names += name
            last = m.range.last + 1
        }
        val rest = line.substring(last)
        if (rest.isNotEmpty()) appendGap(out, rest, shift)
        return Line(out.toString().trimEnd(), chords)
    }

    private fun appendGap(out: StringBuilder, gapIn: String, shiftIn: Int): Int {
        var gap = gapIn
        var shift = shiftIn
        if (shift > 0) {
            var lead = 0
            while (lead < gap.length && gap[lead] == ' ') lead++
            val take = minOf(shift, maxOf(0, lead - 1)) // keep one space between chords
            gap = gap.substring(take)
            shift -= take
        } else if (shift < 0 && gap.isNotEmpty()) {
            gap = " ".repeat(-shift) + gap
            shift = 0
        }
        out.append(gap)
        return shift
    }

    // ---- wrapping -----------------------------------------------------------------------------

    private fun wrap(lines: List<Line>, cols: Int): List<Line> {
        val out = mutableListOf<Line>()
        var i = 0
        while (i < lines.size) {
            val line = lines[i]
            val next = lines.getOrNull(i + 1)

            // a tab staff (optionally with the chord names above it) breaks as one block
            val staffStart = if (line.isStaff) i else if (line.isChordLine && next?.isStaff == true) i + 1 else -1
            if (staffStart >= 0) {
                var end = staffStart
                while (end + 1 < lines.size && lines[end + 1].isStaff) end++
                val block = lines.subList(i, end + 1)
                out += wrapBlock(block, cols)
                i = end + 1
                continue
            }

            // a chord line over a lyric line: break both at the same column
            if (line.isChordLine && next != null && !next.isChordLine && !next.section && next.text.isNotBlank()) {
                out += wrapPair(line, next, cols)
                i += 2
                continue
            }

            out += wrapSingle(line, cols)
            i++
        }
        return out
    }

    /** Where to end a piece that starts at [from]: last space that fits, never inside a chord. */
    private fun breakAt(text: String, from: Int, cols: Int, chords: List<ChordMark>): Int {
        val limit = from + cols
        if (text.length <= limit) return text.length
        var b = limit
        val space = text.lastIndexOf(' ', limit)
        if (space > from + cols / 3) b = space
        return avoidChord(text, from, b, chords)
    }

    /**
     * If [b] falls inside a chord name, move the break back to the space before the word the
     * chord sits on, so the word goes down with its chord instead of being cut in two.
     */
    private fun avoidChord(text: String, from: Int, b: Int, chords: List<ChordMark>): Int {
        val c = chords.firstOrNull { it.start < b && it.end > b } ?: return b
        val space = text.lastIndexOf(' ', c.start)
        return when {
            space > from -> space
            c.start > from -> c.start
            else -> c.end
        }
    }

    private fun wrapSingle(line: Line, cols: Int): List<Line> {
        if (line.text.length <= cols) return listOf(line)
        val out = mutableListOf<Line>()
        var from = 0
        while (from < line.text.length) {
            val b = breakAt(line.text, from, cols, line.chords)
            out += line.cut(from, b)
            from = b
            while (from < line.text.length && line.text[from] == ' ' && line.chords.none { it.start == from }) from++
        }
        return out
    }

    private fun wrapPair(chordLine: Line, lyric: Line, cols: Int): List<Line> {
        val len = maxOf(chordLine.text.length, lyric.text.length)
        if (len <= cols) return listOf(chordLine, lyric)
        val out = mutableListOf<Line>()
        var from = 0
        while (from < len) {
            // pick the break on the lyric, then make sure no chord name is split
            var b = if (from >= lyric.text.length) minOf(len, from + cols)
            else breakAt(lyric.text.padEnd(len), from, cols, chordLine.chords).coerceAtMost(from + cols)
            b = avoidChord(lyric.text.padEnd(len), from, b, chordLine.chords)
            if (b <= from) b = minOf(len, from + cols)
            val c = chordLine.cut(from, b)
            val l = lyric.cut(from, b)
            if (c.text.isNotBlank()) out += c
            out += l
            from = b
            // drop the space we broke on, in both lines, so the next pair starts aligned
            if (from < len && lyric.text.getOrNull(from) == ' ' && chordLine.chords.none { it.start == from }) from++
        }
        return out
    }

    private fun wrapBlock(block: List<Line>, cols: Int): List<Line> {
        val width = block.maxOf { it.text.length }
        if (width <= cols) return block
        // keep each staff's "e|" label on every piece
        val labelLen = block.filter { it.isStaff }.minOfOrNull { it.text.indexOf('|') + 1 } ?: 0
        val body = (cols - labelLen).coerceAtLeast(cols / 2)
        val out = mutableListOf<Line>()
        var from = labelLen
        var first = true
        while (from < width) {
            if (!first) out += Line("")
            val to = from + body
            for (l in block) {
                val label = if (l.isStaff) l.text.substring(0, minOf(labelLen, l.text.length)) else " ".repeat(labelLen)
                out += l.cut(from, to, prefix = label)
            }
            from = to
            first = false
        }
        return out
    }
}
