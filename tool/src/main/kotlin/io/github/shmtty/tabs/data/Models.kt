package io.github.shmtty.tabs.data

import io.github.shmtty.tabs.music.Shape
import io.github.shmtty.tabs.music.Strum
import kotlinx.serialization.Serializable

/** A song version as it appears in lists (search results, recent, favorites). */
@Serializable
data class SongRef(
    val id: Long,
    val url: String,
    val song: String,
    val artist: String,
    val type: String,
    val version: Int = 1,
    val rating: Double = 0.0,
    val votes: Int = 0,
) {
    /** "Artist · Chords · v2" */
    fun detail(withArtist: Boolean = true): String = buildList {
        if (withArtist && artist.isNotBlank()) add(artist)
        add(typeLabel(type))
        if (version > 1) add("v$version")
    }.joinToString("  ·  ")
}

fun typeLabel(type: String): String = when (type) {
    "Tabs" -> "Tab"
    "Bass Tabs" -> "Bass"
    "Ukulele Chords" -> "Ukulele"
    "Drum Tabs" -> "Drums"
    else -> type
}

/** Everything needed to read a song offline. Saved as JSON for favorites. */
@Serializable
data class Song(
    val ref: SongRef,
    val content: String,
    val capo: Int = 0,
    val key: String = "",
    val tuningName: String = "",
    val tuning: String = "",
    /** Guitar shapes published with the song, by chord name. Low string first. */
    val shapes: Map<String, List<Shape>> = emptyMap(),
    val strums: List<Strum> = emptyList(),
)
