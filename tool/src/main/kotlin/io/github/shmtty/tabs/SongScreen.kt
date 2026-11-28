package io.github.shmtty.tabs

import android.view.KeyEvent
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewModelScope
import io.github.shmtty.tabs.data.Library
import io.github.shmtty.tabs.data.Settings
import io.github.shmtty.tabs.data.Song
import io.github.shmtty.tabs.data.SongPrefs
import io.github.shmtty.tabs.data.SongRef
import io.github.shmtty.tabs.music.Sheet
import io.github.shmtty.tabs.ui.Message
import io.github.shmtty.tabs.ui.ScrollColumn
import io.github.shmtty.tabs.ui.ToolSurface
import io.github.shmtty.tabs.ui.heartButton
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.designVerticalPxToSp
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/** Sheet text size, in LightOS design pixels (scaled per screen like LightText). */
private const val SHEET_TEXT_PX = 22f

class SongViewModel(val library: Library, val ref: SongRef) : LightViewModel<Unit>() {
    sealed interface Load {
        data object Loading : Load
        data class Ready(val song: Song) : Load
        data class Failed(val message: String) : Load
    }

    private val _load = MutableStateFlow<Load>(Load.Loading)
    val load: StateFlow<Load> = _load
    val prefs: StateFlow<SongPrefs> = library.songPrefs(ref.id).stateIn(viewModelScope, SharingStarted.Eagerly, SongPrefs())
    val favorite = MutableStateFlow(library.isFavorite(ref.id))
    val scrolling = MutableStateFlow(false)

    /** Lives here, not in the page, so coming back from the chord page lands where you were. */
    val sheetScroll = ScrollState(0)

    init { fetch() }

    fun fetch() {
        _load.value = Load.Loading
        viewModelScope.launch {
            val song = library.loadFavorite(ref.id) ?: try {
                library.source.song(ref.url)
            } catch (e: Exception) {
                _load.value = Load.Failed(e.message ?: "Something went wrong.")
                return@launch
            }
            _load.value = Load.Ready(song)
            library.addRecent(song.ref)
        }
    }

    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        super.onScreenShow(screen)
        favorite.value = library.isFavorite(ref.id)
    }

    override fun onScreenHide(screen: SimpleLightScreen<Unit>) { scrolling.value = false }
    override fun onAppPause() { scrolling.value = false }

    /** Favoriting saves the whole song on the phone so it opens offline. */
    fun toggleFavorite() {
        val song = (_load.value as? Load.Ready)?.song ?: return
        viewModelScope.launch {
            if (favorite.value) library.removeFavorite(song.ref.id) else library.addFavorite(song)
            favorite.value = library.isFavorite(song.ref.id)
        }
    }

    fun toggleCapo() = library.setCapo(ref.id, !prefs.value.capoOn)

    fun toggleScroll() { scrolling.value = !scrolling.value }

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        // While auto-scroll runs, the volume keys set its speed. Otherwise LightOS gets them.
        if (!scrolling.value) return false
        val d = when (keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> 1
            KeyEvent.KEYCODE_VOLUME_DOWN -> -1
            else -> return false
        }
        library.update { it.copy(scrollSpeed = (it.scrollSpeed + d).coerceIn(1, Settings.MAX_SPEED)) }
        return true
    }

    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean =
        scrolling.value && (keyCode == KeyEvent.KEYCODE_VOLUME_UP || keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
}

/**
 * The song page. Tap a chord for its fingering, tap the tuning for the strum pattern,
 * tap anywhere else on the sheet to start or stop auto-scroll; volume keys set its speed.
 */
class SongScreen(sealedActivity: SealedLightActivity, private val ref: SongRef) :
    LightScreen<Unit, SongViewModel>(sealedActivity) {
    override val viewModelClass get() = SongViewModel::class.java
    override fun createViewModel() = SongViewModel(Library.get(lightContext), ref)

    @Composable
    override fun Content() {
        val load by viewModel.load.collectAsState()
        val prefs by viewModel.prefs.collectAsState()
        val settings by viewModel.library.settings.collectAsState()
        val favorite by viewModel.favorite.collectAsState()
        val scrolling by viewModel.scrolling.collectAsState()
        val song = (load as? SongViewModel.Load.Ready)?.song
        val shift = if (song == null || prefs.capoOn) 0 else song.capo
        val rendered = remember(song, shift) { song?.let { Sheet.render(it.content, shift) } }

        ToolSurface {
            Column(modifier = Modifier.fillMaxSize()) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.TwoLineDetail(
                        (song?.ref ?: ref).song,
                        (song?.ref ?: ref).artist,
                    ),
                    rightButton = if (song != null) heartButton(favorite) { viewModel.toggleFavorite() } else null,
                )
                Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                    when (val l = load) {
                        SongViewModel.Load.Loading -> Message("Loading…", modifier = Modifier.align(Alignment.Center))
                        is SongViewModel.Load.Failed -> Message(
                            l.message,
                            modifier = Modifier.align(Alignment.Center).lightClickable { viewModel.fetch() },
                        )
                        is SongViewModel.Load.Ready -> SheetView(
                            content = l.song.content,
                            shift = shift,
                            scroll = viewModel.sheetScroll,
                            speedDp = 6 + settings.scrollSpeed * 6,
                            scrolling = scrolling,
                            onChord = { name ->
                                navigateTo({
                                    ChordsScreen(
                                        it,
                                        title = "Chords",
                                        names = rendered!!.chordNames,
                                        focus = name,
                                        published = if (shift == 0) l.song.shapes else emptyMap(),
                                        tuning = l.song.tuning,
                                    )
                                })
                            },
                            onPage = viewModel::toggleScroll,
                            onEnd = { viewModel.scrolling.value = false },
                        ) {
                            InfoRow(
                                song = l.song,
                                capoOn = prefs.capoOn,
                                onTuning = if (l.song.strums.isNotEmpty()) ({ navigateTo({ StrumScreen(it, l.song) }) }) else null,
                                onToggleCapo = viewModel::toggleCapo,
                            )
                        }
                    }
                }
            }
        }
    }
}

// ---- top of the sheet: tuning (tap for strum) on the left, capo switch on the right --------------------------

@Composable
private fun InfoRow(song: Song, capoOn: Boolean, onTuning: (() -> Unit)?, onToggleCapo: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 1f.gridUnitsAsDp()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val tuning = when {
            song.tuning.isNotBlank() && song.tuningName.isNotBlank() && !song.tuningName.equals("Standard", true) ->
                "${song.tuningName}  ${song.tuning}"
            song.tuning.isNotBlank() -> song.tuning
            song.tuningName.isNotBlank() -> song.tuningName
            else -> "Tuning not listed"
        }
        LightText(
            text = tuning,
            variant = LightTextVariant.Detail,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier
                .weight(1f)
                .let { if (onTuning != null) it.lightClickable(onClick = onTuning) else it }
                .padding(vertical = 0.3f.gridUnitsAsDp()),
        )
        // "Capo: 2nd Fret" ⇄ "Capo: No capo". Songs without a capo just say "No capo".
        val hasCapo = song.capo > 0
        LightText(
            text = if (hasCapo && capoOn) "Capo: ${ordinal(song.capo)} Fret" else "Capo: No capo",
            variant = LightTextVariant.Detail,
            maxLines = 1,
            modifier = Modifier
                .let { if (hasCapo) it.lightClickable(onClick = onToggleCapo) else it }
                .padding(start = 1f.gridUnitsAsDp(), top = 0.3f.gridUnitsAsDp(), bottom = 0.3f.gridUnitsAsDp()),
        )
    }
}

/** 1st, 2nd, 3rd, 4th … 11th, 12th, 13th … 21st */
private fun ordinal(n: Int): String {
    val suffix = if (n % 100 in 11..13) "th" else when (n % 10) { 1 -> "st"; 2 -> "nd"; 3 -> "rd"; else -> "th" }
    return "$n$suffix"
}

// ---- the sheet ------------------------------------------------------------------------------

@Composable
private fun SheetView(
    content: String,
    shift: Int,
    scroll: ScrollState,
    speedDp: Int,
    scrolling: Boolean,
    onChord: (String) -> Unit,
    onPage: () -> Unit,
    onEnd: () -> Unit,
    header: @Composable () -> Unit,
) = BoxWithConstraints(modifier = Modifier.fillMaxSize().padding(horizontal = 1f.gridUnitsAsDp())) {
    val colors = LightThemeTokens.colors
    val density = LocalDensity.current
    val style = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontSize = SHEET_TEXT_PX.designVerticalPxToSp(),
        lineHeight = (SHEET_TEXT_PX * 1.4f).designVerticalPxToSp(),
        color = colors.content,
    )
    // Wrap to however many monospace characters fit across the screen.
    val measurer = rememberTextMeasurer()
    val charWidth = remember(style) { measurer.measure("0".repeat(20), style).size.width / 20f }
    // width is known in this same layout pass, so the wrapped text (and the saved scroll
    // position) is right on the first frame back from the chord page
    val columns = if (charWidth > 0f) (constraints.maxWidth / charWidth).toInt() else 0
    val rendered = remember(content, shift, columns) { Sheet.render(content, shift, columns) }
    val text = remember(rendered, colors) {
        buildAnnotatedString {
            append(rendered.text)
            rendered.chords.forEach { addStyle(SpanStyle(fontWeight = FontWeight.Bold), it.start, it.end) }
            rendered.sections.forEach {
                addStyle(SpanStyle(color = colors.contentSecondary, letterSpacing = 1.5.sp), it.first, it.last + 1)
            }
        }
    }
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }

    // Auto-scroll: a steady glide at a constant speed.
    LaunchedEffect(scrolling, speedDp) {
        if (!scrolling) return@LaunchedEffect
        val pxPerSecond = with(density) { speedDp.dp.toPx() }
        var last = 0L
        while (true) {
            val reachedEnd = withFrameNanos { t ->
                if (last != 0L) scroll.dispatchRawDelta(pxPerSecond * (t - last) / 1_000_000_000f)
                last = t
                scroll.value >= scroll.maxValue
            }
            if (reachedEnd && last != 0L) { onEnd(); break }
        }
    }

    ScrollColumn(modifier = Modifier.fillMaxSize(), state = scroll) {
        // the tuning row scrolls away with the sheet
        header()
        Text(
            text = text,
            style = style,
            softWrap = true,
            onTextLayout = { layout = it },
            modifier = Modifier
                .fillMaxWidth()
                .pointerInput(rendered) {
                    detectTapGestures { pos ->
                        val l = layout ?: return@detectTapGestures
                        val hit = chordAt(l, rendered, pos, slop = 14.dp.toPx())
                        if (hit != null) onChord(hit) else onPage()
                    }
                },
        )
        Spacer(modifier = Modifier.height(6f.gridUnitsAsDp()))
    }
}

private fun chordAt(l: TextLayoutResult, r: Sheet.Rendered, pos: Offset, slop: Float): String? {
    if (r.chords.isEmpty()) return null
    val line = l.getLineForVerticalPosition(pos.y)
    return r.chords.asSequence()
        .filter { it.end > it.start && l.getLineForOffset(it.start) == line }
        .firstOrNull { m ->
            val a = l.getBoundingBox(m.start)
            val b = l.getBoundingBox(m.end - 1)
            Rect(a.left - slop, a.top - slop, b.right + slop, b.bottom + slop).contains(pos)
        }?.name
}
