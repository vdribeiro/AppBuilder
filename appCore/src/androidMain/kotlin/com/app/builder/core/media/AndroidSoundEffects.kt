package com.app.builder.core.media

import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.SoundPool
import com.app.builder.applicationContext
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.test.ExcludeFromTesting

/** Android [SoundEffects] implementation backed by one [SoundPool]. */
@ExcludeFromTesting
internal class AndroidSoundEffects: SoundEffects() {

    /**
     * A sound decoded by the [SoundPool].
     *
     * @property id The id the [SoundPool] gave the sound.
     * @property loaded If the [SoundPool] has finished decoding the sound.
     * @property pending If the sound was played before it was loaded, to play once it is.
     */
    private class Sound(
        val id: Int,
        var loaded: Boolean = false,
        var pending: Boolean = false,
    )

    /** The sounds the [soundPool] holds, by their resource. */
    private val sounds = mutableMapOf<String, Sound>()

    /** Creates the [SoundPool] once the first sound is loaded. */
    private val lazySoundPool = lazy {
        val attributes = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_GAME)
            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
            .build()
        SoundPool.Builder().setMaxStreams(MAX_STREAMS).setAudioAttributes(attributes).build().apply {
            setOnLoadCompleteListener { _, id, status ->
                val sound = sounds.values.firstOrNull { it.id == id } ?: return@setOnLoadCompleteListener
                if (status != 0) return@setOnLoadCompleteListener Telemetry.error(tag = TAG, message = "Unable to load sound $id with status $status")
                sound.loaded = true
                if (sound.pending) play(sound.id, 1f, 1f, 1, 0, 1f)
                sound.pending = false
            }
        }
    }
    /** The [SoundPool] holding every sound. */
    private val soundPool: SoundPool by lazySoundPool

    override val available: Boolean = runCatching {
        applicationContext.packageManager.hasSystemFeature(PackageManager.FEATURE_AUDIO_OUTPUT)
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to check sound effects availability", throwable = it)
    }.getOrDefault(defaultValue = false)

    /** Hands a sound bundled in the `assets/` folder to the [SoundPool], which decodes it in the background. */
    override fun platformLoad(sound: String) {
        super.platformLoad(sound = sound)
        applicationContext.assets.openFd(sound).use { sounds[sound] = Sound(id = soundPool.load(it, 1)) }
    }

    override fun platformPlay(sound: String) {
        super.platformPlay(sound = sound)
        val loaded = sounds[sound] ?: return
        if (loaded.loaded) soundPool.play(loaded.id, 1f, 1f, 1, 0, 1f) else loaded.pending = true
    }

    override fun platformUnload(sound: String) {
        super.platformUnload(sound = sound)
        sounds.remove(key = sound)?.let { soundPool.unload(it.id) }
    }

    override fun platformDispose() {
        super.platformDispose()
        sounds.clear()
        if (lazySoundPool.isInitialized()) soundPool.release()
    }

    companion object {
        private const val TAG = "AndroidSoundEffects"
        /** The sounds the [SoundPool] can play at the same time. */
        private const val MAX_STREAMS = 8
    }
}

internal actual fun createSoundEffects(): SoundEffects = AndroidSoundEffects()
