package com.app.builder.core.media

import com.app.builder.core.config.ClientFlags
import com.app.builder.core.telemetry.Telemetry

/** Player of short sounds held decoded in memory, intended to be extended by platform-specific implementations. */
open class SoundEffects {

    /** If sound effects are available on this device. */
    open val available: Boolean = false

    /** How many times each sound was loaded and not unloaded yet, by its resource. */
    private val loads = mutableMapOf<String, Int>()

    /**
     * Loads a sound into memory. A sound loaded more than once stays loaded until it is unloaded as many times.
     *
     * @param sound The resource to load.
     */
    fun load(sound: String) {
        runCatching {
            if (!available) return
            val count = loads[sound] ?: 0
            loads[sound] = count + 1
            if (count == 0) platformLoad(sound = sound)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to load sound $sound", throwable = it)
        }
    }

    /**
     * Plays a loaded sound from its beginning, over whatever is already playing. Ignored when the sound is not loaded or the `audio` flag is off.
     *
     * @param sound The resource to play.
     */
    fun play(sound: String) {
        runCatching {
            if (!ClientFlags.value.audio || !available || sound !in loads) return
            platformPlay(sound = sound)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to play sound $sound", throwable = it)
        }
    }

    /**
     * Undoes one [load] of a sound, releasing the sound once every load is undone.
     *
     * @param sound The resource to unload.
     */
    fun unload(sound: String) {
        runCatching {
            val count = loads[sound] ?: return
            if (count > 1) {
                loads[sound] = count - 1
            } else {
                loads.remove(key = sound)
                platformUnload(sound = sound)
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to unload sound $sound", throwable = it)
        }
    }

    /** Unloads every sound and releases platform resources. */
    fun dispose() {
        loads.clear()
        runCatching {
            platformDispose()
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Error disposing sound effects", throwable = it)
        }
    }

    /**
     * Decodes a sound into memory.
     *
     * @param sound The resource to decode.
     */
    protected open fun platformLoad(sound: String) {}

    /**
     * Plays a decoded sound from its beginning.
     *
     * @param sound The resource to play.
     */
    protected open fun platformPlay(sound: String) {}

    /**
     * Releases a decoded sound.
     *
     * @param sound The resource to release.
     */
    protected open fun platformUnload(sound: String) {}

    /** Release platform resources. */
    protected open fun platformDispose() {}

    companion object {
        private const val TAG = "SoundEffects"

        /**
         * Creates a [SoundEffects].
         *
         * @return [SoundEffects] instance.
         */
        internal fun create(): SoundEffects = runCatching {
            createSoundEffects().also { Telemetry.info(tag = TAG, message = "Sound Effects created") }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to create the Sound Effects and returning a no-op instance", throwable = it)
        }.getOrDefault(defaultValue = SoundEffects())
    }
}

/**
 * Creates a platform-specific [SoundEffects].
 *
 * @return A new instance of [SoundEffects].
 */
internal expect fun createSoundEffects(): SoundEffects
