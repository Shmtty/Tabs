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
import io.github.shmtty.tabs.data.SongRef
import io.github.shmtty.tabs.data.SongSource
import io.github.shmtty.tabs.ui.Message
import io.github.shmtty.tabs.ui.ScrollColumn
import io.github.shmtty.tabs.ui.SongRow
import io.github.shmtty.tabs.ui.ToolSurface
import com.thelightphone.sdk.LightScreen
import com.thelightphone.sdk.LightViewModel
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightBarButton
import com.thelightphone.sdk.ui.LightIcons
import com.thelightphone.sdk.ui.LightText
import com.thelightphone.sdk.ui.LightTextVariant
import com.thelightphone.sdk.ui.LightTopBar
import com.thelightphone.sdk.ui.LightTopBarCenter
import com.thelightphone.sdk.ui.gridUnitsAsDp
import com.thelightphone.sdk.ui.lightClickable
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

class ResultsViewModel(private val library: Library, initialQuery: String) : LightViewModel<Unit>() {
    data class State(
        val query: String,
        val results: List<SongRef> = emptyList(),
        val loading: Boolean = true,
        val error: String? = null,
        val page: Int = 0,
        val pages: Int = 1,
    ) {
        val hasMore get() = page in 1 until pages
    }

    private val _state = MutableStateFlow(State(initialQuery))
    val state: StateFlow<State> = _state
    private var job: Job? = null

    init { search(initialQuery) }

    fun search(query: String) {
        _state.value = State(query)
        load(1)
    }

    fun more() { if (!_state.value.loading && _state.value.hasMore) load(_state.value.page + 1) }

    fun retry() = load(if (_state.value.results.isEmpty()) 1 else _state.value.page + 1)

    private fun load(page: Int) {
        job?.cancel()
        val s = _state.value
        _state.value = s.copy(loading = true, error = null)
        job = viewModelScope.launch {
            _state.value = try {
                val p = library.source.search(s.query, SongSource.TYPE_ALL, page)
                val merged = (s.results + p.results).distinctBy { it.id }
                _state.value.copy(results = merged, loading = false, page = p.page, pages = p.pages)
            } catch (e: Exception) {
                _state.value.copy(loading = false, error = e.message ?: "Something went wrong.")
            }
        }
    }
}

class ResultsScreen(sealedActivity: SealedLightActivity, private val query: String) :
    LightScreen<Unit, ResultsViewModel>(sealedActivity) {
    override val viewModelClass get() = ResultsViewModel::class.java
    override fun createViewModel() = ResultsViewModel(Library.get(lightContext), query)

    private fun searchAgain() {
        navigateTo(::SearchScreen) { q -> viewModel.search(q) }
    }

    @Composable
    override fun Content() {
        val state by viewModel.state.collectAsState()
        ToolSurface {
            Column(modifier = Modifier.fillMaxSize()) {
                LightTopBar(
                    leftButton = LightBarButton.LightIcon(icon = LightIcons.BACK, onClick = { goBack() }),
                    center = LightTopBarCenter.Text(state.query, onClick = ::searchAgain),
                    rightButton = LightBarButton.LightIcon(icon = LightIcons.SEARCH, onClick = ::searchAgain),
                    modifier = Modifier.padding(bottom = 0.5f.gridUnitsAsDp()),
                )
                when {
                    state.results.isEmpty() && state.loading ->
                        Message("Searching…", modifier = Modifier.weight(1f))
                    state.results.isEmpty() && state.error != null ->
                        Message(state.error!!, modifier = Modifier.weight(1f).lightClickable { viewModel.retry() })
                    state.results.isEmpty() ->
                        Message("No matches", modifier = Modifier.weight(1f))
                    else -> ScrollColumn(
                        modifier = Modifier
                            .weight(1f)
                            .fillMaxWidth()
                            .padding(horizontal = 1f.gridUnitsAsDp()),
                    ) {
                        state.results.forEach { ref ->
                            SongRow(ref, onClick = { navigateTo({ SongScreen(it, ref) }) })
                        }
                        val footer = when {
                            state.loading -> "Loading…"
                            state.error != null -> "Couldn't load more"
                            state.hasMore -> "MORE RESULTS"
                            else -> null
                        }
                        if (footer != null) {
                            LightText(
                                text = footer,
                                variant = if (state.hasMore && !state.loading && state.error == null) LightTextVariant.Button else LightTextVariant.Detail,
                                lighten = state.loading,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .lightClickable(enabled = !state.loading) {
                                        if (state.error != null) viewModel.retry() else viewModel.more()
                                    }
                                    .padding(vertical = 1f.gridUnitsAsDp()),
                            )
                        }
                    }
                }
            }
        }
    }
}
