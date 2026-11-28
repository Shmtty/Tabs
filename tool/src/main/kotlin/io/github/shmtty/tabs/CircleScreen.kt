package io.github.shmtty.tabs

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector1D
import androidx.compose.animation.core.exponentialDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.shmtty.tabs.music.ChordQuery
import io.github.shmtty.tabs.music.Keys
import io.github.shmtty.tabs.ui.ToolSurface
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.designVerticalPxToSp
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.hypot
import kotlin.math.min
import kotlin.math.sin

private const val STEP = 30f            // degrees per key
private const val MAX_SPIN = 1800f      // degrees per second, so a hard flick stays readable

/** Circle of fifths. Spin it with a finger; tap a key to see the chords in it. */
class CircleScreen(sealedActivity: SealedLightActivity) : SimpleLightScreen<Unit>(sealedActivity) {
    // Kept on the screen so the wheel is where you left it when you come back from a key.
    private val rotation = Animatable(0f)

    /** Tapping the middle of the wheel opens a search box just for chords. */
    private fun searchChord() {
        navigateTo({ SearchScreen(it, title = "Chord") }) { typed ->
            val chord = ChordQuery.normalize(typed)
            navigateTo({ ChordsScreen(it, title = chord ?: typed, names = listOfNotNull(chord)) })
        }
    }

    @Composable
    override fun Content() {
        val scope = rememberCoroutineScope()
        ToolSurface {
            Column(modifier = Modifier.fillMaxSize()) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                )
                BoxWithConstraints(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(1f.gridUnitsAsDp()),
                    contentAlignment = Alignment.Center,
                ) {
                    Wheel(
                        size = min(maxWidth.value, maxHeight.value).dp,
                        rotation = rotation,
                        scope = scope,
                        onKey = { key -> navigateTo({ ChordsScreen(it, title = Keys.title(key), names = Keys.chords(key), degrees = true) }) },
                        onCenter = ::searchChord,
                    )
                }
            }
        }
    }
}

@Composable
private fun Wheel(
    size: Dp,
    rotation: Animatable<Float, AnimationVector1D>,
    scope: CoroutineScope,
    onKey: (String) -> Unit,
    onCenter: () -> Unit,
) {
    val colors = LightThemeTokens.colors
    val measurer = rememberTextMeasurer()
    val majorStyle = TextStyle(color = colors.content, fontSize = 32f.designVerticalPxToSp())
    val minorStyle = TextStyle(color = colors.contentSecondary, fontSize = 22f.designVerticalPxToSp())
    val majors = remember(majorStyle) { Keys.MAJORS.map { measurer.measure(it, majorStyle) } }
    val minors = remember(minorStyle) { Keys.MINORS.map { measurer.measure(it, minorStyle) } }
    val decay = remember { exponentialDecay<Float>(frictionMultiplier = 1.2f) }

    // let go and it coasts to a stop wherever friction leaves it (no snapping to a key)
    fun coast(velocity: Float) {
        scope.launch { rotation.animateDecay(velocity.coerceIn(-MAX_SPIN, MAX_SPIN), decay) }
    }

    Canvas(
        modifier = Modifier
            .size(size)
            .pointerInput(Unit) {
                val center = Offset(this.size.width / 2f, this.size.height / 2f)
                val radius = min(this.size.width, this.size.height) / 2f
                // 0° at the top, growing clockwise
                fun angleOf(p: Offset) =
                    Math.toDegrees(atan2((p.x - center.x).toDouble(), (center.y - p.y).toDouble())).toFloat()

                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    scope.launch { rotation.stop() } // catching the wheel stops it
                    var last = angleOf(down.position)
                    var angle = rotation.value
                    var dragging = false
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, Offset(angle, 0f))

                    while (true) {
                        val event = awaitPointerEvent()
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            if (dragging) coast(tracker.calculateVelocity().x)
                            else if (hypot(change.position.x - center.x, change.position.y - center.y) < radius * 0.36f) onCenter()
                            else keyAt(change.position, center, radius, rotation.value)?.let(onKey)
                            break
                        }
                        val now = angleOf(change.position)
                        var d = now - last
                        if (d > 180f) d -= 360f
                        if (d < -180f) d += 360f
                        last = now
                        if (!dragging && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            dragging = true
                        }
                        // near the middle the angle jumps around, so ignore movement there
                        val fromCenter = hypot(change.position.x - center.x, change.position.y - center.y)
                        if (dragging && fromCenter > radius * 0.15f) {
                            angle += d
                            val a = angle
                            scope.launch { rotation.snapTo(a) }
                            tracker.addPosition(change.uptimeMillis, Offset(angle, 0f))
                        }
                        if (dragging) change.consume()
                    }
                }
            },
    ) {
        val c = Offset(this.size.width / 2f, this.size.height / 2f)
        val r = min(this.size.width, this.size.height) / 2f
        val outer = r * 0.98f
        val mid = r * 0.66f
        val inner = r * 0.36f
        val line = 1.5.dp.toPx()

        drawCircle(colors.content, outer, c, style = Stroke(line))
        drawCircle(colors.content, mid, c, style = Stroke(line))
        drawCircle(colors.content, inner, c, style = Stroke(line))

        val rot = rotation.value
        for (i in 0 until 12) {
            val t = Math.toRadians((rot + i * STEP + STEP / 2).toDouble())
            val dx = sin(t).toFloat()
            val dy = -cos(t).toFloat()
            drawLine(colors.content, Offset(c.x + dx * inner, c.y + dy * inner), Offset(c.x + dx * outer, c.y + dy * outer), line)
        }
        // labels move around the circle but never turn
        for (i in 0 until 12) {
            val t = Math.toRadians((rot + i * STEP).toDouble())
            val dx = sin(t).toFloat()
            val dy = -cos(t).toFloat()
            val maj = majors[i]
            val ro = (outer + mid) / 2f
            drawText(maj, topLeft = Offset(c.x + dx * ro - maj.size.width / 2f, c.y + dy * ro - maj.size.height / 2f))
            val min = minors[i]
            val ri = (mid + inner) / 2f
            drawText(min, topLeft = Offset(c.x + dx * ri - min.size.width / 2f, c.y + dy * ri - min.size.height / 2f))
        }
    }
}

/** Which key a point lands on, given how far the wheel has turned. Null outside the rings. */
private fun keyAt(p: Offset, center: Offset, radius: Float, rotation: Float): String? {
    val d = hypot(p.x - center.x, p.y - center.y)
    val ring = when {
        d > radius * 0.98f || d < radius * 0.36f -> return null
        d >= radius * 0.66f -> Keys.MAJORS
        else -> Keys.MINORS
    }
    val angle = Math.toDegrees(atan2((p.x - center.x).toDouble(), (center.y - p.y).toDouble())).toFloat()
    val rel = angle - rotation
    val index = ((floor((rel + STEP / 2) / STEP).toInt() % 12) + 12) % 12
    return ring[index]
}
