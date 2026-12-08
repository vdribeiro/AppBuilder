package com.app.builder.ui.media

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import com.app.builder.core.media.SoundEffects
import com.app.builder.ui.lifecycle.Register

/**
 * Creates and remembers a [SoundEffects] that is disposed when it leaves the composition.
 *
 * @return [SoundEffects] instance.
 */
@Composable
fun rememberSoundEffects(): SoundEffects = remember { SoundEffects.create() }.also { soundEffects ->
    Register(soundEffects, onDispose = { soundEffects.dispose() })
}

/**
 * Keeps a sound loaded in a [SoundEffects] while in the composition, unloading it when leaving.
 *
 * @param soundEffects The [SoundEffects] holding the sound.
 * @param sound The resource to play.
 * @return Plays the sound from its beginning.
 */
@Composable
fun rememberSound(soundEffects: SoundEffects, sound: String): () -> Unit {
    DisposableEffect(key1 = soundEffects, key2 = sound) {
        soundEffects.load(sound = sound)
        onDispose { soundEffects.unload(sound = sound) }
    }

    return remember(key1 = soundEffects, key2 = sound) { { soundEffects.play(sound = sound) } }
}
