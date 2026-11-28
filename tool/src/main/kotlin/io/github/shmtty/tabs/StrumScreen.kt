package io.github.shmtty.tabs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import io.github.shmtty.tabs.data.Song
import io.github.shmtty.tabs.ui.ScrollColumn
import io.github.shmtty.tabs.ui.StrumMeasure
import io.github.shmtty.tabs.ui.ToolSurface
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp

/** The song's strumming patterns, one measure per row. */
class StrumScreen(sealedActivity: SealedLightActivity, private val song: Song) :
    SimpleLightScreen<Unit>(sealedActivity) {

    @Composable
    override fun Content() {
        ToolSurface {
            Column(modifier = Modifier.fillMaxSize()) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text("Strum"),
                )
                ScrollColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth()
                        .padding(horizontal = 1f.gridUnitsAsDp()),
                ) {
                    song.strums.forEach { s ->
                        LightText(text = s.part, variant = LightTextVariant.Copy, modifier = Modifier.padding(top = 0.5f.gridUnitsAsDp()))
                        val meta = listOfNotNull(
                            s.bpm.takeIf { it > 0 }?.let { "$it BPM" },
                            if (s.triplet) "Triplets" else null,
                        ).joinToString("  ·  ")
                        if (meta.isNotEmpty()) LightText(text = meta, variant = LightTextVariant.Detail, lighten = true)
                        s.measures().forEach { m ->
                            Spacer(modifier = Modifier.height(0.8f.gridUnitsAsDp()))
                            StrumMeasure(s, m, height = 4.5f.gridUnitsAsDp())
                        }
                        Spacer(modifier = Modifier.height(1.5f.gridUnitsAsDp()))
                    }
                }
            }
        }
    }
}
