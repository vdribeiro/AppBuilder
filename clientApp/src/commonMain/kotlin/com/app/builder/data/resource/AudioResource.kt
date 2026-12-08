package com.app.builder.data.resource

/**
 * A type-safe registry for audio assets, serving as a centralized index for music tracks and sound effects.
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
    data object Click: AudioResource(path = "tracks/click.wav")
    /** A short rising tone. */
    data object Catch: AudioResource(path = "tracks/catch.wav")
    /** A short falling tone. */
    data object Miss: AudioResource(path = "tracks/miss.wav")
    /** Four notes falling down a chord. */
    data object RoundOver: AudioResource(path = "tracks/round_over.wav")
    /** Five notes climbing quickly up a chord. */
    data object NewBest: AudioResource(path = "tracks/new_best.wav")
    /** An alarm alternating between two tones. */
    data object Alarm: AudioResource(path = "tracks/alarm.wav")
    /** The first note of a rising scale of nine notes. */
    data object Note0: AudioResource(path = "tracks/note_0.wav")
    /** The second note of a rising scale of nine notes. */
    data object Note1: AudioResource(path = "tracks/note_1.wav")
    /** The third note of a rising scale of nine notes. */
    data object Note2: AudioResource(path = "tracks/note_2.wav")
    /** The fourth note of a rising scale of nine notes. */
    data object Note3: AudioResource(path = "tracks/note_3.wav")
    /** The fifth note of a rising scale of nine notes. */
    data object Note4: AudioResource(path = "tracks/note_4.wav")
    /** The sixth note of a rising scale of nine notes. */
    data object Note5: AudioResource(path = "tracks/note_5.wav")
    /** The seventh note of a rising scale of nine notes. */
    data object Note6: AudioResource(path = "tracks/note_6.wav")
    /** The eighth note of a rising scale of nine notes. */
    data object Note7: AudioResource(path = "tracks/note_7.wav")
    /** The ninth note of a rising scale of nine notes. */
    data object Note8: AudioResource(path = "tracks/note_8.wav")

    companion object {
        /** The tracks to play with the music player. */
        internal val music: List<AudioResource> by lazy { listOf(Ping, Chime, Pulse, Drone) }
        /** The sounds to play with the sound effects. */
        internal val sounds: List<AudioResource> by lazy {
            listOf(Click, Catch, Miss, RoundOver, NewBest, Alarm, Note0, Note1, Note2, Note3, Note4, Note5, Note6, Note7, Note8)
        }
    }
}
