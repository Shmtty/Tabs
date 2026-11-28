package io.github.shmtty.tabs.music

import kotlinx.serialization.Serializable

/** One strumming pattern as published with a song. Each beat code is one subdivision. */
@Serializable
data class Strum(
    val part: String,
    val bpm: Int,
    val denominator: Int,   // 8 = eighth notes, 16 = sixteenths
    val triplet: Boolean,
    val beats: List<Int>,
) {
    enum class Stroke { Down, Up, PalmMute, Hold, Rest }
    enum class Effect { None, Mute, Accent }
    data class Beat(val stroke: Stroke, val effect: Effect)

    val slotsPerMeasure: Int
        get() = when {
            triplet -> if (denominator == 16) 24 else 12
            denominator == 16 -> 16
            denominator == 8 -> 8
            else -> 4
        }

    fun decoded(): List<Beat> = beats.map { decode(it) }

    fun measures(): List<List<Beat>> = decoded().chunked(slotsPerMeasure)

    /** Counting label under a slot: "1", "&", or "" (same scheme the source uses). */
    fun label(i: Int): String = if (triplet) {
        when {
            i % 3 != 0 -> ""
            denominator == 16 -> if ((i / 3) % 2 == 1) "&" else (i / 6 + 1).toString()
            else -> (i / 3 + 1).toString()
        }
    } else when (denominator) {
        8 -> if (i % 2 == 1) "&" else (i / 2 + 1).toString()
        16 -> if (i % 2 == 1) "" else if (i % 4 != 0) "&" else (i / 4 + 1).toString()
        else -> (i + 1).toString()
    }

    companion object {
        fun decode(code: Int): Beat = when (code) {
            1 -> Beat(Stroke.Down, Effect.None)
            2 -> Beat(Stroke.Down, Effect.Mute)
            3 -> Beat(Stroke.Down, Effect.Accent)
            101 -> Beat(Stroke.Up, Effect.None)
            102 -> Beat(Stroke.Up, Effect.Mute)
            103 -> Beat(Stroke.Up, Effect.Accent)
            201 -> Beat(Stroke.PalmMute, Effect.None)
            202 -> Beat(Stroke.Hold, Effect.None)
            else -> Beat(Stroke.Rest, Effect.None)
        }
    }
}
