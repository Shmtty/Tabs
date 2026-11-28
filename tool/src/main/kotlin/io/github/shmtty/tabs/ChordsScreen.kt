package io.github.shmtty.tabs

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import io.github.shmtty.tabs.data.Library
import io.github.shmtty.tabs.music.Instrument
import io.github.shmtty.tabs.music.Shape
import io.github.shmtty.tabs.music.Theory
import io.github.shmtty.tabs.music.Voicings
import io.github.shmtty.tabs.ui.FretDiagram
import io.github.shmtty.tabs.ui.Message
import io.github.shmtty.tabs.ui.PianoDiagram
import io.github.shmtty.tabs.ui.ToolSurface
import io.github.shmtty.tabs.ui.noteNames
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable

/**
 * Fingerings for a list of chords: a song's chords (opened at the one that was tapped), or
 * the chords of a key from the circle of fifths.
 *
 * [published] are guitar shapes that came with the song; anything else is worked out here.
 */
class ChordsScreen(
    sealedActivity: SealedLightActivity,
    private val title: String,
    private val names: List<String>,
    private val focus: String? = null,
    private val published: Map<String, List<Shape>> = emptyMap(),
    private val tuning: String = "",
    /** Show each chord's scale degree before its name ("1: F", "2: Gm"), for key pages. */
    private val degrees: Boolean = false,
) : SimpleLightScreen<Unit>(sealedActivity) {

    @Composable
    override fun Content() {
        val library = remember { Library.get(lightContext) }
        val settings by library.settings.collectAsState()
        val instrument = settings.instrument
        val strings = remember { Theory.tuning(tuning) }
        // one chord (from chord search) sits centered; a list goes two to a row
        val perRow = if (instrument == Instrument.Piano || names.size == 1) 1 else 2
        val rows = names.chunked(perRow)
        val listState = rememberLazyListState()

        LaunchedEffect(instrument) {
            val i = focus?.let { names.indexOf(it) } ?: -1
            if (i >= 0) listState.scrollToItem(i / perRow)
        }

        ToolSurface {
            Column(modifier = Modifier.fillMaxSize()) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text(title),
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 1.5f.gridUnitsAsDp())
                        .padding(top = 0.5f.gridUnitsAsDp(), bottom = 1f.gridUnitsAsDp()),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Instrument.entries.forEach { i ->
                        LightText(
                            text = i.label,
                            variant = LightTextVariant.Detail,
                            underline = i == instrument,
                            lighten = i != instrument,
                            modifier = Modifier
                                .lightClickable { library.update { it.copy(instrument = i) } }
                                .padding(vertical = 0.4f.gridUnitsAsDp()),
                        )
                    }
                }
                if (names.isEmpty()) {
                    Message("No matching chord", modifier = Modifier.weight(1f))
                    return@Column
                }
                LazyColumn(state = listState, modifier = Modifier.weight(1f).fillMaxWidth()) {
                    items(rows) { row ->
                        Row(modifier = Modifier.fillMaxWidth().padding(bottom = 1f.gridUnitsAsDp())) {
                            row.forEach { name ->
                                Box(modifier = Modifier.weight(1f)) {
                                    val label = if (degrees) "${names.indexOf(name) + 1}: $name" else name
                                    ChordCell(name, label, instrument, strings, highlighted = name == focus)
                                }
                            }
                            if (row.size < perRow) Spacer(modifier = Modifier.weight(1f))
                        }
                    }
                }
            }
        }
    }

    @Composable
    private fun ChordCell(name: String, label: String, instrument: Instrument, strings: IntArray?, highlighted: Boolean) {
        val chord = remember(name) { Theory.parse(name) }
        val shapes: List<Shape> = remember(name, instrument) {
            when (instrument) {
                Instrument.Piano -> emptyList()
                Instrument.Guitar -> published[name].takeIf { !it.isNullOrEmpty() }
                    ?: chord?.let { Voicings.shapes(it, Instrument.Guitar, strings) }.orEmpty()
                Instrument.Ukulele -> chord?.let { Voicings.shapes(it, Instrument.Ukulele, null) }.orEmpty()
            }
        }
        var index by rememberSaveable(name, instrument) { mutableIntStateOf(0) }
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .let { m -> if (shapes.size > 1) m.lightClickable { index = (index + 1) % shapes.size } else m },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            LightText(text = label, variant = LightTextVariant.Subheading, underline = highlighted, maxLines = 1)
            when {
                instrument == Instrument.Piano && chord != null -> {
                    Spacer(modifier = Modifier.height(0.5f.gridUnitsAsDp()))
                    PianoDiagram(chord, width = 23f.gridUnitsAsDp(), height = 5f.gridUnitsAsDp())
                    LightText(text = noteNames(chord), variant = LightTextVariant.Detail, lighten = true)
                }
                shapes.isNotEmpty() -> {
                    FretDiagram(shapes[index.coerceIn(0, shapes.lastIndex)], width = 10f.gridUnitsAsDp(), height = 10.5f.gridUnitsAsDp())
                    if (shapes.size > 1) {
                        LightText(text = "${index + 1} of ${shapes.size}", variant = LightTextVariant.Superfine, lighten = true)
                    }
                }
                else -> LightText(
                    text = "—",
                    variant = LightTextVariant.Copy,
                    lighten = true,
                    modifier = Modifier.padding(vertical = 3f.gridUnitsAsDp()),
                )
            }
        }
    }
}
