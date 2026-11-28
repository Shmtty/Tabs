package io.github.shmtty.tabs.music

/**
 * Reads a chord typed any reasonable way and returns its standard symbol:
 * "a", "AM", "Am", "a minor", "A sharp", "a#", "A flat 7", "e flat minor seventh",
 * "C major 7", "Bb dim", "d over f sharp", "G/B", "Asus", "A suspended 2", "C add nine"…
 *
 * Typing on a phone keyboard often comes out in capitals, so case is ignored: "AM" reads
 * as A minor. Use "maj" or "major" for major sevenths ("Amaj7", "A major 7").
 */
object ChordQuery {
    private val NUMBER_WORDS = mapOf(
        "two" to "2", "second" to "2", "2nd" to "2",
        "four" to "4", "fourth" to "4", "4th" to "4",
        "five" to "5", "fifth" to "5", "5th" to "5",
        "six" to "6", "sixth" to "6", "6th" to "6",
        "seven" to "7", "seventh" to "7", "7th" to "7",
        "nine" to "9", "ninth" to "9", "9th" to "9",
        "eleven" to "11", "eleventh" to "11", "11th" to "11",
        "thirteen" to "13", "thirteenth" to "13", "13th" to "13",
    )
    private val FILLER = setOf("chord", "chords", "key", "of", "the", "in", "a", "an", "triad", "note")
    private val QUALITY_START = listOf("m", "maj", "min", "dim", "aug", "sus", "add", "ma", "mi")

    fun normalize(input: String): String? {
        var s = input.trim()
            .replace('♯', '#').replace('♭', 'b')
            .replace("Δ", "maj").replace("°", " dim ").replace("ø", " m7b5 ")
            .lowercase()
            .replace(Regex("\\s+"), " ")
        if (s.isEmpty() || s[0] !in 'a'..'g') return null

        // slash bass: "/f#", " over f sharp", " slash g", " bass e", " with e in the bass"
        var bass = ""
        Regex("(?:/|\\s(?:over|slash|on|bass|with)\\s)\\s*([a-g])\\s*(#|sharp|b|flat)?(?:\\s*in the bass)?\\s*$")
            .find(s)?.let { m ->
                bass = "/" + m.groupValues[1].uppercase() + accidental(m.groupValues[2])
                s = s.substring(0, m.range.first).trimEnd()
            }

        val root = s[0].uppercaseChar().toString()
        var rest = s.substring(1).trimStart()

        // accidental right after the root
        var acc = ""
        when {
            rest.startsWith("#") -> { acc = "#"; rest = rest.substring(1) }
            rest.startsWith("sharp") -> { acc = "#"; rest = rest.substring(5) }
            rest.startsWith("flat") -> { acc = "b"; rest = rest.substring(4) }
            rest.startsWith("b") && isFlatB(rest) -> { acc = "b"; rest = rest.substring(1) }
        }

        val suffix = quality(rest.trim()) ?: return null
        val symbol = root + acc + suffix + bass
        return symbol.takeIf { Theory.parse(it) != null }
    }

    /** "b" after a root is a flat unless it starts a word like "bass". */
    private fun isFlatB(rest: String): Boolean {
        val after = rest.substring(1).trimStart()
        if (after.isEmpty() || !after[0].isLetter()) return true
        return QUALITY_START.any { after.startsWith(it) } || rest.length > 1 && !rest[1].isLetter()
    }

    private fun accidental(word: String) = when (word) { "#", "sharp" -> "#"; "b", "flat" -> "b"; else -> "" }

    /** Turns the words after the root into a suffix Theory.parse understands. */
    private fun quality(text: String): String? {
        if (text.isEmpty()) return ""
        val tokens = text
            .replace("half-diminished", "halfdim").replace("half diminished", "halfdim")
            .replace("minor major", "mmaj").replace("min maj", "mmaj")
            .replace(Regex("([a-z])(\\d)"), "$1 $2")   // "add9" -> "add 9", "maj7" -> "maj 7"
            .replace(Regex("(\\d)([a-z#])"), "$1 $2")  // "7b9" -> "7 b9" -> handled below
            .split(' ', '-', ',').filter { it.isNotBlank() }
        val out = StringBuilder()
        var i = 0
        while (i < tokens.size) {
            val t = NUMBER_WORDS[tokens[i]] ?: tokens[i]
            val next = tokens.getOrNull(i + 1)?.let { NUMBER_WORDS[it] ?: it }
            when {
                t in FILLER -> Unit
                t == "major" || t == "maj" || t == "ma" -> out.append("maj")
                t == "minor" || t == "min" || t == "mi" || t == "m" -> out.append("m")
                t == "mmaj" -> out.append("mMaj")
                t == "dominant" || t == "dom" -> Unit
                t == "diminished" || t == "dim" || t == "o" -> out.append("dim")
                t == "halfdim" -> out.append("m7b5")
                t == "augmented" || t == "aug" || t == "+" -> out.append("aug")
                t == "suspended" || t == "sus" -> out.append("sus")
                t == "added" || t == "add" -> out.append("add")
                t == "power" -> out.append("5")
                (t == "flat" || t == "b") && next?.all { it.isDigit() } == true -> { out.append("b").append(next); i++ }
                (t == "sharp" || t == "#") && next?.all { it.isDigit() } == true -> { out.append("#").append(next); i++ }
                t.matches(Regex("[b#]\\d+")) -> out.append(t)
                t.all { it.isDigit() } -> out.append(t)
                t.matches(Regex("m7b5|mmaj\\d*|maj\\d*|sus\\d|add\\d+|dim\\d?|aug|m\\d+")) -> out.append(t.replace("mmaj", "mMaj"))
                else -> return null
            }
            i++
        }
        var q = out.toString()
        if (q == "maj") q = ""                      // "A major" is just A
        if (q == "sus") q = "sus4"
        if (q.startsWith("majmaj")) q = q.substring(3)
        return q
    }
}
