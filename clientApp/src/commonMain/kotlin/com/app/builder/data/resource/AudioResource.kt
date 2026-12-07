package com.app.builder.data.resource

/**
 * A type-safe registry for audio assets, serving as a centralized index for background music and ambient tracks.
 * Eliminates the need for hardcoded string paths to reduce the risk of asset resolution errors.
 *
 * @property path The asset's path relative to `commonMain/resources`, including the `tracks/` prefix.
 */
sealed class AudioResource(val path: String) {
    /** A short notification ping sound. */
    data object Ping: AudioResource(path = "tracks/ping.mp3")
    /** An arpeggio climbing and falling back through a major chord. */
    data object Chime: AudioResource(path = "tracks/chime.mp3")
    /** A low note re-struck at a steady beat. */
    data object Pulse: AudioResource(path = "tracks/pulse.mp3")
    /** A sustained ambient chord under a slow tremolo. */
    data object Drone: AudioResource(path = "tracks/drone.mp3")
    /** A short click. */
    data object Click: AudioResource(path = "tracks/click.mp3")
    /** A short rising tone. */
    data object Catch: AudioResource(path = "tracks/catch.mp3")
    /** A short falling tone. */
    data object Miss: AudioResource(path = "tracks/miss.mp3")
    /** Four notes falling down a chord. */
    data object RoundOver: AudioResource(path = "tracks/round_over.mp3")
    /** Five notes climbing quickly up a chord. */
    data object NewBest: AudioResource(path = "tracks/new_best.mp3")
    /** An alarm alternating between two tones. */
    data object Alarm: AudioResource(path = "tracks/alarm.mp3")
    /**
     * A note of a rising scale of nine notes.
     *
     * @param index The note's position on the scale, from `0` to `8`.
     */
    class Note(index: Int): AudioResource(path = "tracks/note_$index.mp3")
}
