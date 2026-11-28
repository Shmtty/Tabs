package io.github.shmtty.tabs.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import io.github.shmtty.tabs.music.Shape
import io.github.shmtty.tabs.music.Theory
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.designVerticalPxToSp

private const val FRETS_SHOWN = 5

/** Line-drawn chord box: strings vertical, low string on the left. */
@Composable
fun FretDiagram(shape: Shape, width: Dp, height: Dp) {
    val color = LightThemeTokens.colors.content
    val dim = LightThemeTokens.colors.contentSecondary
    val measurer = rememberTextMeasurer()
    val labelStyle = TextStyle(color = dim, fontSize = 16f.designVerticalPxToSp())
    Canvas(modifier = Modifier.size(width, height)) {
        val n = shape.frets.size
        if (n == 0) return@Canvas
        val base = if (shape.maxFret <= FRETS_SHOWN) 1 else shape.minFret
        val left = size.width * 0.2f
        val right = size.width * 0.92f
        val top = size.height * 0.16f
        val bottom = size.height * 0.98f
        val sx = (right - left) / (n - 1)
        val fy = (bottom - top) / FRETS_SHOWN
        val r = minOf(sx, fy) * 0.3f
        val line = size.width / 110f

        for (s in 0 until n) drawLine(color, Offset(left + s * sx, top), Offset(left + s * sx, bottom), line)
        for (f in 0..FRETS_SHOWN) drawLine(color, Offset(left, top + f * fy), Offset(right, top + f * fy), line)
        if (base == 1) {
            drawLine(color, Offset(left, top), Offset(right, top), line * 4)
        } else {
            val t = measurer.measure(base.toString(), labelStyle)
            drawText(t, topLeft = Offset(left - r * 1.6f - t.size.width, top + fy / 2 - t.size.height / 2))
        }
        for (b in shape.barres) {
            val rel = b.fret - base + 1
            if (rel !in 1..FRETS_SHOWN) continue
            val y = top + (rel - 0.5f) * fy
            drawRoundRect(
                color,
                topLeft = Offset(left + b.from * sx - r, y - r),
                size = Size((b.to - b.from) * sx + 2 * r, 2 * r),
                cornerRadius = CornerRadius(r, r),
            )
        }
        val markY = top - fy * 0.45f
        shape.frets.forEachIndexed { s, f ->
            val x = left + s * sx
            when {
                f < 0 -> {
                    val k = r * 0.7f
                    drawLine(color, Offset(x - k, markY - k), Offset(x + k, markY + k), line * 1.5f)
                    drawLine(color, Offset(x - k, markY + k), Offset(x + k, markY - k), line * 1.5f)
                }
                f == 0 -> drawCircle(color, r * 0.7f, Offset(x, markY), style = Stroke(line * 1.5f))
                else -> {
                    val rel = f - base + 1
                    if (rel in 1..FRETS_SHOWN) drawCircle(color, r, Offset(x, top + (rel - 0.5f) * fy))
                }
            }
        }
    }
}

/** Two octaves of keys with the chord's notes marked; the bass note gets a ring. */
@Composable
fun PianoDiagram(chord: Theory.Chord, width: Dp, height: Dp) {
    val color = LightThemeTokens.colors.content
    val bg = LightThemeTokens.colors.background
    Canvas(modifier = Modifier.size(width, height)) {
        val whites = 14
        val ww = size.width / whites
        val line = size.width / 260f
        val blackH = size.height * 0.6f
        val blackW = ww * 0.6f
        val whitePcs = intArrayOf(0, 2, 4, 5, 7, 9, 11)
        val blackAfterWhite = mapOf(0 to 1, 1 to 3, 3 to 6, 4 to 8, 5 to 10) // white index -> black pc

        // Notes to mark, voiced upward from the lowest note.
        val lowest = chord.lowest
        val marked = mutableSetOf(lowest)
        val rootStart = if (chord.bass != null && chord.root < chord.bass) chord.root + 12 else chord.root
        for (iv in chord.intervals) {
            var midi = rootStart + iv
            while (midi >= 24) midi -= 12
            marked += midi
        }

        fun whiteX(i: Int) = i * ww
        for (i in 0 until whites) {
            drawRect(color, Offset(whiteX(i), 0f), Size(ww, size.height), style = Stroke(line))
        }
        for (oct in 0..1) for ((wi, pc) in blackAfterWhite) {
            val x = whiteX(oct * 7 + wi + 1) - blackW / 2
            drawRect(color, Offset(x, 0f), Size(blackW, blackH))
            val note = oct * 12 + pc
            if (note in marked) {
                val c = Offset(x + blackW / 2, blackH - blackW * 0.7f)
                drawCircle(bg, blackW * 0.3f, c)
            }
        }
        for (oct in 0..1) whitePcs.forEachIndexed { wi, pc ->
            val note = oct * 12 + pc
            if (note in marked) {
                val c = Offset(whiteX(oct * 7 + wi) + ww / 2, size.height - ww * 0.75f)
                if (note == lowest && chord.bass != null) drawCircle(color, ww * 0.3f, c, style = Stroke(line * 3))
                else drawCircle(color, ww * 0.3f, c)
            }
        }
    }
}

/** "C  E  G" for a chord, using the chord's own spelling preference. */
fun noteNames(chord: Theory.Chord): String {
    val flats = chord.symbol.length > 1 && chord.symbol[1] == 'b'
    val names = chord.intervals.map { Theory.name(chord.root + it, flats) }.distinct()
    val bass = chord.bass?.let { Theory.name(it, flats) }
    return (listOfNotNull(bass) + names).distinct().joinToString("  ")
}
