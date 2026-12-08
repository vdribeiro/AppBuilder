package com.app.builder.core.media

import kotlinx.cinterop.ExperimentalForeignApi
import platform.AVFAudio.AVAudioPlayer
import platform.Foundation.NSBundle
import platform.Foundation.NSURL
import com.app.builder.test.ExcludeFromTesting

/** Apple [SoundEffects] implementation backed by a few [AVAudioPlayer] instances per sound. */
@ExcludeFromTesting
internal class AppleSoundEffects: SoundEffects() {

    /**
     * A sound held in memory.
     *
     * @property url The URL of the resource.
     * @property voices The [AVAudioPlayer] instances playing the sound, each with its audio buffers already filled. There are at most [MAX_VOICES].
     * @property next Index of the voice to restart when every voice is playing.
     */
    private class Sound(
        val url: NSURL,
        val voices: MutableList<AVAudioPlayer>,
        var next: Int = 0,
    )

    /** The loaded sounds, by their resource. */
    private val sounds = mutableMapOf<String, Sound>()

    override val available: Boolean = true

    /** Resolves a sound from the main app bundle, which is where the resource files are copied to, and creates its first voice. */
    override fun platformLoad(sound: String) {
        super.platformLoad(sound = sound)
        val url = NSBundle.mainBundle.URLForResource(
            name = sound.substringBeforeLast(delimiter = '.'),
            withExtension = sound.substringAfterLast(delimiter = '.'),
        ) ?: error(message = "Unable to get resource $sound")
        sounds[sound] = Sound(url = url, voices = mutableListOf(voice(url = url)))
    }

    /** Plays the sound on a voice that is not playing, on a new voice while there are fewer than [MAX_VOICES], or else on the voice restarted longest ago. */
    override fun platformPlay(sound: String) {
        super.platformPlay(sound = sound)
        val loaded = sounds[sound] ?: return
        val voice = loaded.voices.firstOrNull { !it.playing } ?: if (loaded.voices.size < MAX_VOICES) {
            voice(url = loaded.url).also { loaded.voices.add(element = it) }
        } else {
            loaded.voices[loaded.next].also { loaded.next = (loaded.next + 1) % MAX_VOICES }
        }
        voice.currentTime = 0.0
        voice.play()
    }

    override fun platformUnload(sound: String) {
        super.platformUnload(sound = sound)
        sounds.remove(key = sound)?.voices?.forEach { it.stop() }
    }

    override fun platformDispose() {
        super.platformDispose()
        sounds.values.forEach { sound -> sound.voices.forEach { it.stop() } }
        sounds.clear()
    }

    /**
     * Creates an [AVAudioPlayer] holding a sound with its audio buffers filled.
     *
     * @param url The URL of the resource.
     * @return The prepared [AVAudioPlayer].
     */
    @OptIn(ExperimentalForeignApi::class)
    private fun voice(url: NSURL): AVAudioPlayer = AVAudioPlayer(contentsOfURL = url, error = null).apply { prepareToPlay() }

    companion object {
        /** The times a sound can play at the same time. */
        private const val MAX_VOICES = 4
    }
}

internal actual fun createSoundEffects(): SoundEffects = AppleSoundEffects()
