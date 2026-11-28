package io.github.shmtty.tabs.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import io.github.shmtty.tabs.music.Instrument
import io.github.shmtty.tabs.music.Voicings
import com.thelightphone.sdk.SealedLightContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File

/** Remembered choices. There is no settings screen; these follow what you last did. */
data class Settings(
    val scrollSpeed: Int = 3,              // 1..10, volume keys while auto-scrolling
    val instrument: Instrument = Instrument.Guitar,
) {
    companion object {
        const val MAX_SPEED = 10
    }
}

/** Per-song choices. */
data class SongPrefs(val capoOn: Boolean = true)

/**
 * Favorites (full songs saved as files, so they open offline), the recent list, and settings.
 * One instance per process.
 */
class Library private constructor(filesDir: File, private val store: DataStore<Preferences>) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val json = Json { ignoreUnknownKeys = true; encodeDefaults = false }
    private val favoritesDir = File(filesDir, "favorites").apply { mkdirs() }
    private val recentFile = File(filesDir, "recent.json")

    val source = SongSource()

    // ---- settings ---------------------------------------------------------------------------

    private object K {
        val speed = intPreferencesKey("scrollSpeed")
        val instrument = intPreferencesKey("instrument")
        fun capo(id: Long) = booleanPreferencesKey("capo_$id")
    }

    val settings: StateFlow<Settings> = store.data.map { p ->
        Settings(
            scrollSpeed = (p[K.speed] ?: 3).coerceIn(1, Settings.MAX_SPEED),
            instrument = Instrument.entries.getOrElse(p[K.instrument] ?: 0) { Instrument.Guitar },
        )
    }.stateIn(scope, SharingStarted.Eagerly, Settings())

    fun songPrefs(id: Long): Flow<SongPrefs> = store.data.map { p ->
        SongPrefs(capoOn = p[K.capo(id)] ?: true)
    }

    fun update(block: (Settings) -> Settings) {
        scope.launch {
            store.edit { p ->
                val s = block(settings.value)
                p[K.speed] = s.scrollSpeed
                p[K.instrument] = s.instrument.ordinal
            }
        }
    }

    fun setCapo(id: Long, on: Boolean) {
        scope.launch { store.edit { if (on) it.remove(K.capo(id)) else it[K.capo(id)] = false } }
    }

    // ---- favorites --------------------------------------------------------------------------

    private val _favorites = MutableStateFlow<List<SongRef>>(emptyList())
    val favorites: StateFlow<List<SongRef>> = _favorites.asStateFlow()

    private fun favFile(id: Long) = File(favoritesDir, "$id.json")

    fun isFavorite(id: Long) = favFile(id).isFile

    suspend fun loadFavorite(id: Long): Song? = withContext(Dispatchers.IO) {
        favFile(id).takeIf { it.isFile }?.let { f ->
            runCatching { json.decodeFromString(Song.serializer(), f.readText()) }.getOrNull()
        }?.let { s ->
            s.copy(
                ref = s.ref.cleaned(),
                content = SongSource.cleanText(s.content),
                // favorites saved by 1.0.x can carry a barre on A-type shapes; drop it
                shapes = s.shapes.mapValues { (_, list) -> list.map(Voicings::withoutNeedlessBarre) },
            )
        }
    }

    suspend fun addFavorite(song: Song) = withContext(Dispatchers.IO) {
        val tmp = File(favoritesDir, "${song.ref.id}.tmp")
        tmp.writeText(json.encodeToString(Song.serializer(), song))
        tmp.renameTo(favFile(song.ref.id))
        refreshFavorites()
    }

    suspend fun removeFavorite(id: Long) = withContext(Dispatchers.IO) {
        favFile(id).delete()
        refreshFavorites()
    }

    suspend fun refreshFavorites() = withContext(Dispatchers.IO) {
        _favorites.value = (favoritesDir.listFiles() ?: emptyArray())
            .filter { it.name.endsWith(".json") }
            .mapNotNull { f -> runCatching { json.decodeFromString(Song.serializer(), f.readText()).ref.cleaned() }.getOrNull() }
            .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER, SongRef::artist).thenBy(String.CASE_INSENSITIVE_ORDER, SongRef::song))
    }

    // ---- recent -----------------------------------------------------------------------------

    private val _recent = MutableStateFlow<List<SongRef>>(emptyList())
    val recent: StateFlow<List<SongRef>> = _recent.asStateFlow()
    private val refList = ListSerializer(SongRef.serializer())

    suspend fun refreshRecent() = withContext(Dispatchers.IO) {
        _recent.value = recentFile.takeIf { it.isFile }
            ?.let { runCatching { json.decodeFromString(refList, it.readText()) }.getOrNull() }
            .orEmpty()
            .map { it.cleaned() }
    }

    suspend fun addRecent(ref: SongRef) = withContext(Dispatchers.IO) {
        val list = (listOf(ref) + _recent.value.filter { it.id != ref.id }).take(MAX_RECENT)
        _recent.value = list
        recentFile.writeText(json.encodeToString(refList, list))
    }

    suspend fun removeRecent(id: Long) = withContext(Dispatchers.IO) {
        val list = _recent.value.filter { it.id != id }
        _recent.value = list
        recentFile.writeText(json.encodeToString(refList, list))
    }

    private fun SongRef.cleaned() = copy(song = SongSource.cleanText(song), artist = SongSource.cleanText(artist))

    companion object {
        private const val MAX_RECENT = 30

        @Volatile private var instance: Library? = null

        fun get(ctx: SealedLightContext): Library = instance ?: synchronized(this) {
            instance ?: Library(ctx.filesDir, ctx.dataStore).also { lib ->
                instance = lib
                lib.scope.launch { lib.refreshRecent(); lib.refreshFavorites() }
            }
        }
    }
}
