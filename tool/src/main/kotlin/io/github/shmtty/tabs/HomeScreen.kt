package io.github.shmtty.tabs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.viewModelScope
import io.github.shmtty.tabs.data.Library
import io.github.shmtty.tabs.ui.Message
import io.github.shmtty.tabs.ui.ScrollColumn
import io.github.shmtty.tabs.ui.SongRow
import io.github.shmtty.tabs.ui.TintedPainter
import io.github.shmtty.tabs.ui.ToolSurface
import io.github.shmtty.tabs.ui.heartButton
import com.thelightphone.sdk.InitialScreen
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightBottomBar
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightThemeTokens
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlinx.coroutines.launch

class HomeViewModel(val library: Library) : LightViewModel<Unit>() {
    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        super.onScreenShow(screen)
        viewModelScope.launch { library.refreshRecent() }
    }
}

/** First screen: what you played recently. Favorites and search along the bottom. */
@InitialScreen
class HomeScreen(sealedActivity: SealedLightActivity) : LightScreen<Unit, HomeViewModel>(sealedActivity) {
    override val viewModelClass get() = HomeViewModel::class.java
    override fun createViewModel() = HomeViewModel(Library.get(lightContext))

    private fun search() {
        navigateTo(::SearchScreen) { query -> navigateTo({ ResultsScreen(it, query) }) }
    }

    @Composable
    override fun Content() {
        val recent by viewModel.library.recent.collectAsState()
        ToolSurface {
            Column(modifier = Modifier.fillMaxSize()) {
                LightTopBar(
                    center = LightTopBarCenter.Text("Recent"),
                    modifier = Modifier.padding(bottom = 0.5f.gridUnitsAsDp()),
                )
                if (recent.isEmpty()) {
                    Message("Nothing here yet", modifier = Modifier.weight(1f))
                } else {
                    ScrollColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 1f.gridUnitsAsDp()),
                    ) {
                        recent.forEach { ref ->
                            SongRow(ref, onClick = { navigateTo({ SongScreen(it, ref) }) })
                        }
                    }
                }
                LightBottomBar(
                    listOf(
                        heartButton(filled = false) { navigateTo(::FavoritesScreen) },
                        LightBarButton.Icon(
                            painter = TintedPainter(painterResource(R.drawable.ic_music_note), LightThemeTokens.colors.content),
                            onClick = { navigateTo(::CircleScreen) },
                            contentDescription = "Circle of fifths",
                        ),
                        LightBarButton.LightIcon(icon = LightIcons.SEARCH, onClick = ::search),
                    ),
                )
            }
        }
    }
}
