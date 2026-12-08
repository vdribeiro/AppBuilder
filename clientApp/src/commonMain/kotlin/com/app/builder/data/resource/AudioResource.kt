package com.app.builder.data.resource

/**
 * A type-safe registry for audio assets, serving as a centralized index for music tracks and sound effects.
 * Eliminates the need for hardcoded string paths to reduce the risk of asset resolution errors.
 *
 * @property path The asset's path relative to `commonMain/resources`, including the `tracks/` prefix.
 */
sealed class AudioResource(val path: String) {
    /** A fast loop in a minor key with a driving beat. */
    data object Rush: AudioResource(path = "tracks/rush.mp3")
    /** A mid-tempo loop in a major key with a bouncing bass. */
    data object Groove: AudioResource(path = "tracks/groove.mp3")
    /** A slow loop of soft chords without drums. */
    data object Calm: AudioResource(path = "tracks/calm.mp3")
    /** A fast track that builds for ten seconds to a final chord. */
    data object Sprint: AudioResource(path = "tracks/sprint.mp3")
    /** A frantic track in a minor key that builds for thirty seconds to a final chord. */
    data object Mayhem: AudioResource(path = "tracks/mayhem.mp3")
    /** A sparse, sneaking track that builds for thirty seconds to a final chord. */
    data object Hunt: AudioResource(path = "tracks/hunt.mp3")
    /** A track of arpeggios with a quiet middle that builds for sixty seconds to a final chord. */
    data object Circuit: AudioResource(path = "tracks/circuit.mp3")
    /** A steady loop in a major key whose melody climbs a step at a time. */
    data object Tower: AudioResource(path = "tracks/tower.mp3")
    /** A slow loop of bell notes over a ticking clock. */
    data object Dial: AudioResource(path = "tracks/dial.mp3")
    /** An easy shuffling loop in a major key with a plucked melody. */
    data object Shelves: AudioResource(path = "tracks/shelves.mp3")
    /** A loop of a stuttering arpeggio over a low hum, in a minor key. */
    data object Fuse: AudioResource(path = "tracks/fuse.mp3")
    /** A loop of a walking bass under a whistled tune, in a major key. */
    data object Stroll: AudioResource(path = "tracks/stroll.mp3")
    /** A laid-back loop in a major key with rim clicks on a syncopated beat. */
    data object Shuffle: AudioResource(path = "tracks/shuffle.mp3")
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
        internal val music: List<AudioResource> by lazy { listOf(Rush, Groove, Calm, Sprint, Mayhem, Hunt, Circuit, Tower, Dial, Shelves, Fuse, Stroll, Shuffle) }
        /** The sounds to play with the sound effects. */
        internal val sounds: List<AudioResource> by lazy {
            listOf(Click, Catch, Miss, RoundOver, NewBest, Alarm, Note0, Note1, Note2, Note3, Note4, Note5, Note6, Note7, Note8)
        }
    }
}
