package com.app.builder.core.media

import java.util.concurrent.atomic.AtomicInteger
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.SourceDataLine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.test.ExcludeFromTesting

/** Desktop [SoundEffects] implementation writing decoded sounds to a few audio lines that stay open, shared by the sounds of the same audio format. */
@ExcludeFromTesting
internal class DesktopSoundEffects: SoundEffects() {

    /**
     * A sound decoded into memory.
     *
     * @property data The decoded audio of the sound.
     * @property format The audio format of [data].
     */
    private class Sound(val data: ByteArray, val format: AudioFormat)

    /**
     * An open and started audio line, where a playback starts without preparing anything.
     *
     * @property line The audio line.
     * @property writer Counts the writes started on the line; a write stops as soon as it is not the latest one.
     * @property busy If the latest write has not finished playing.
     */
    private class Voice(
        val line: SourceDataLine,
        val writer: AtomicInteger = AtomicInteger(),
        @Volatile var busy: Boolean = false,
    )

    /**
     * The voices playing one audio format.
     *
     * @property voices The open voices. There are at most [MAX_VOICES].
     * @property next Index of the voice to take over when every voice is busy.
     */
    private class Pool(val voices: MutableList<Voice> = mutableListOf(), var next: Int = 0)

    /** The loaded sounds, by their resource. */
    private val sounds = mutableMapOf<String, Sound>()
    /** The pool of each audio format, by the description of the format. */
    private val pools = mutableMapOf<String, Pool>()
    /** Scope writing the sounds to their lines on [Dispatcher.IO]. */
    private val scope = CoroutineScope(context = SupervisorJob())

    override val available: Boolean = true

    /** Decodes the sound and opens the first voice of its audio format when the format has none. */
    override fun platformLoad(sound: String) {
        super.platformLoad(sound = sound)
        // Resources are resolved via the thread's context class loader, which on JVM points to the JAR's root where the resource files are placed.
        val resourceUrl = Thread.currentThread().contextClassLoader.getResource(sound) ?: error(message = "Unable to get resource for $sound")
        val loaded = AudioSystem.getAudioInputStream(resourceUrl).use { Sound(data = it.readAllBytes(), format = it.format) }
        sounds[sound] = loaded
        pool(format = loaded.format).apply { if (voices.isEmpty()) voices.add(element = open(format = loaded.format)) }
    }

    /** Plays the sound on a voice that is not busy, on a new voice while there are fewer than [MAX_VOICES], or else on the voice taken over longest ago. */
    override fun platformPlay(sound: String) {
        super.platformPlay(sound = sound)
        val loaded = sounds[sound] ?: return
        val pool = pool(format = loaded.format)
        val voice = pool.voices.firstOrNull { !it.busy } ?: if (pool.voices.size < MAX_VOICES) {
            open(format = loaded.format).also { pool.voices.add(element = it) }
        } else {
            pool.voices[pool.next].also { pool.next = (pool.next + 1) % MAX_VOICES }
        }
        write(voice = voice, data = loaded.data)
    }

    /** Drops the decoded audio of the sound; the voices stay open for the other sounds. */
    override fun platformUnload(sound: String) {
        super.platformUnload(sound = sound)
        sounds.remove(key = sound)
    }

    override fun platformDispose() {
        super.platformDispose()
        scope.cancel()
        sounds.clear()
        pools.values.forEach { pool ->
            pool.voices.forEach {
                it.writer.incrementAndGet()
                it.line.close()
            }
        }
        pools.clear()
    }

    /**
     * Gets the pool of an audio format, creating it when the format has none.
     *
     * @param format The audio format.
     * @return The [Pool] of the format.
     */
    private fun pool(format: AudioFormat): Pool = pools.getOrPut(key = format.toString()) { Pool() }

    /**
     * Opens and starts an audio line for an audio format.
     *
     * @param format The audio format the line plays.
     * @return The new [Voice].
     */
    private fun open(format: AudioFormat): Voice = Voice(
        line = AudioSystem.getSourceDataLine(format).apply {
            // A small line buffer keeps the delay between writing the audio and hearing it short.
            open(format, format.frameSize * LINE_BUFFER_FRAMES)
            start()
        }
    )

    /**
     * Writes audio to the line of a voice from its beginning, replacing the write the voice had.
     *
     * @param voice The voice to play on.
     * @param data The decoded audio to write.
     */
    private fun write(voice: Voice, data: ByteArray) {
        val writer = voice.writer.incrementAndGet()
        voice.busy = true
        voice.line.flush()
        scope.launch(context = Dispatcher.IO) {
            val chunk = voice.line.format.frameSize * WRITE_FRAMES
            var position = 0
            // Writing in small chunks lets a newer write take over the line without waiting for this one.
            while (position < data.size && voice.writer.get() == writer) {
                position += voice.line.write(data, position, minOf(a = chunk, b = data.size - position))
            }
            if (voice.writer.get() != writer) return@launch
            voice.line.drain()
            if (voice.writer.get() == writer) voice.busy = false
        }
    }

    companion object {
        /** The sounds of one audio format that can play at the same time. */
        private const val MAX_VOICES = 4
        /** The size of a line buffer, in frames. */
        private const val LINE_BUFFER_FRAMES = 1024
        /** The frames written to a line at a time. */
        private const val WRITE_FRAMES = 128
    }
}

internal actual fun createSoundEffects(): SoundEffects = DesktopSoundEffects()
