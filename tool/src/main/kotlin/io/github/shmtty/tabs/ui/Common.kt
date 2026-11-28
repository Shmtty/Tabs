package io.github.shmtty.tabs.ui

import androidx.compose.foundation.LocalOverscrollFactory
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import io.github.shmtty.tabs.R
import io.github.shmtty.tabs.data.SongRef
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTheme
import com.thelightphone.sdk.ui.LightThemeController
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable

/** Every screen: Light theme, background, full size. */
@Composable
fun ToolSurface(content: @Composable BoxScope.() -> Unit) {
    val colors by LightThemeController.colors.collectAsState()
    LightTheme(colors = colors) {
        // No overscroll stretch or glow: lists just stop at their ends.
        CompositionLocalProvider(LocalOverscrollFactory provides null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(LightThemeTokens.colors.background),
                content = content,
            )
        }
    }
}

/** A plain scrolling column: no scroll bar, no overscroll effects. */
@Composable
fun ScrollColumn(
    modifier: Modifier = Modifier,
    state: ScrollState = rememberScrollState(),
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(modifier = modifier.verticalScroll(state), content = content)
}

/** Song name on top, "Artist · Chords · v2" below. */
@Composable
fun SongRow(ref: SongRef, onClick: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .lightClickable(onClick = onClick)
            .padding(vertical = 0.6f.gridUnitsAsDp()),
    ) {
        LightText(
            text = ref.song.ifBlank { "Untitled" },
            variant = LightTextVariant.Copy,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        LightText(
            text = ref.detail(),
            variant = LightTextVariant.Detail,
            lighten = true,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A single centered line. */
@Composable
fun Message(text: String, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .fillMaxWidth()
            .padding(horizontal = 2f.gridUnitsAsDp()),
        contentAlignment = Alignment.Center,
    ) {
        LightText(text = text, variant = LightTextVariant.Copy, align = TextAlign.Center)
    }
}

/** Draws any painter in the theme's content color (bar buttons don't tint custom icons). */
class TintedPainter(private val base: Painter, private val color: Color) : Painter() {
    override val intrinsicSize: Size get() = base.intrinsicSize
    override fun DrawScope.onDraw() {
        with(base) { draw(size, colorFilter = ColorFilter.tint(color)) }
    }
}

@Composable
fun heartButton(filled: Boolean, onClick: () -> Unit) = LightBarButton.Icon(
    painter = TintedPainter(
        painterResource(if (filled) R.drawable.ic_heart else R.drawable.ic_heart_outline),
        LightThemeTokens.colors.content,
    ),
    onClick = onClick,
    contentDescription = if (filled) "Favorited" else "Favorite",
)
