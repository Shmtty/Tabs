package io.github.shmtty.tabs.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import io.github.shmtty.tabs.music.Strum
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.designVerticalPxToSp

/**
 * One measure: an arrow per stroke (down / up), ">" over accents, "×" on muted strokes,
 * "PM" for palm mutes, a dot where the hand keeps moving without hitting the strings.
 * Counts ("1 & 2 &") run underneath.
 */
@Composable
fun StrumMeasure(strum: Strum, beats: List<Strum.Beat>, height: Dp) {
    val color = LightThemeTokens.colors.content
    val dim = LightThemeTokens.colors.contentSecondary
    val measurer = rememberTextMeasurer()
    val countStyle = TextStyle(color = dim, fontSize = 16f.designVerticalPxToSp())
    val markStyle = TextStyle(color = color, fontSize = 18f.designVerticalPxToSp(), fontWeight = FontWeight.Bold)
    val pmStyle = markStyle.copy(fontSize = 14f.designVerticalPxToSp())
    val slots = strum.slotsPerMeasure
    Canvas(modifier = Modifier.fillMaxWidth().height(height)) {
        val sw = size.width / slots
        val arrowTop = size.height * 0.22f
        val arrowBottom = size.height * 0.68f
        val line = (sw * 0.09f).coerceIn(2f, 6f)
        val head = (sw * 0.28f).coerceAtMost(size.height * 0.12f)
        for (i in 0 until slots) {
            val cx = sw * (i + 0.5f)
            val label = strum.label(i)
            if (label.isNotEmpty()) {
                val t = measurer.measure(label, countStyle)
                drawText(t, topLeft = Offset(cx - t.size.width / 2f, size.height - t.size.height))
            }
            val beat = beats.getOrNull(i) ?: continue
            val mid = (arrowTop + arrowBottom) / 2
            when (beat.stroke) {
                Strum.Stroke.Down, Strum.Stroke.Up -> {
                    val down = beat.stroke == Strum.Stroke.Down
                    val tip = if (down) arrowBottom else arrowTop
                    val tail = if (down) arrowTop else arrowBottom
                    drawLine(color, Offset(cx, tail), Offset(cx, tip), line, StrokeCap.Round)
                    val dir = if (down) -1 else 1
                    val p = Path().apply {
                        moveTo(cx - head * 0.8f, tip + dir * head)
                        lineTo(cx, tip)
                        lineTo(cx + head * 0.8f, tip + dir * head)
                    }
                    drawPath(p, color, style = Stroke(line, cap = StrokeCap.Round))
                    if (beat.effect == Strum.Effect.Mute) {
                        val k = head * 0.6f
                        drawLine(color, Offset(cx - k, mid - k), Offset(cx + k, mid + k), line * 0.8f)
                        drawLine(color, Offset(cx - k, mid + k), Offset(cx + k, mid - k), line * 0.8f)
                    }
                    if (beat.effect == Strum.Effect.Accent) {
                        val t = measurer.measure(">", markStyle)
                        drawText(t, topLeft = Offset(cx - t.size.width / 2f, 0f))
                    }
                }
                Strum.Stroke.PalmMute -> {
                    val t = measurer.measure("PM", pmStyle)
                    drawText(t, topLeft = Offset(cx - t.size.width / 2f, mid - t.size.height / 2f))
                }
                Strum.Stroke.Hold -> drawCircle(dim, line * 0.8f, Offset(cx, mid))
                Strum.Stroke.Rest -> drawLine(dim, Offset(cx - head * 0.6f, mid), Offset(cx + head * 0.6f, mid), line)
            }
        }
    }
}
