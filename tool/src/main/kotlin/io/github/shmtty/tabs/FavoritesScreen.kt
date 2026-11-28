package io.github.shmtty.tabs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewModelScope
import io.github.shmtty.tabs.data.Library
import io.github.shmtty.tabs.ui.Message
import io.github.shmtty.tabs.ui.ScrollColumn
import io.github.shmtty.tabs.ui.SongRow
import io.github.shmtty.tabs.ui.ToolSurface
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import kotlinx.coroutines.launch

class FavoritesViewModel(val library: Library) : LightViewModel<Unit>() {
    override fun onScreenShow(screen: SimpleLightScreen<Unit>) {
        super.onScreenShow(screen)
        viewModelScope.launch { library.refreshFavorites() }
    }
}

/** Favorites are saved on the phone, so this list always works offline. */
class FavoritesScreen(sealedActivity: SealedLightActivity) :
    LightScreen<Unit, FavoritesViewModel>(sealedActivity) {
    override val viewModelClass get() = FavoritesViewModel::class.java
    override fun createViewModel() = FavoritesViewModel(Library.get(lightContext))

    @Composable
    override fun Content() {
        val favorites by viewModel.library.favorites.collectAsState()
        ToolSurface {
            Column(modifier = Modifier.fillMaxSize()) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text("Favorites"),
                    modifier = Modifier.padding(bottom = 0.5f.gridUnitsAsDp()),
                )
                if (favorites.isEmpty()) {
                    Message("No favorites yet", modifier = Modifier.weight(1f))
                } else {
                    ScrollColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 1f.gridUnitsAsDp()),
                    ) {
                        favorites.forEach { ref ->
                            SongRow(ref, onClick = { navigateTo({ SongScreen(it, ref) }) })
                        }
                    }
                }
            }
        }
    }
}
