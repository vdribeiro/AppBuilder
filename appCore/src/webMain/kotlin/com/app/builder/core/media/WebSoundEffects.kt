package com.app.builder.core.media

import com.app.builder.test.ExcludeFromTesting

/** Web [SoundEffects] implementation backed by Web Audio buffers, played through one audio context. */
@ExcludeFromTesting
internal class WebSoundEffects: SoundEffects() {

    /** The Web Audio sounds, by their resource. */
    private val sounds = mutableMapOf<String, JsAny>()

    override val available: Boolean = true

    override fun platformLoad(sound: String) {
        super.platformLoad(sound = sound)
        sounds[sound] = createSound(url = sound)
    }

    override fun platformPlay(sound: String) {
        super.platformPlay(sound = sound)
        sounds[sound]?.let { playSound(sound = it) }
    }

    override fun platformUnload(sound: String) {
        super.platformUnload(sound = sound)
        sounds.remove(key = sound)
    }

    override fun platformDispose() {
        super.platformDispose()
        sounds.clear()
    }
}

/**
 * Creates a Web Audio sound: fetches and decodes a resource into an audio buffer held in memory, played through one audio context shared by every sound.
 * A sound played before it is decoded plays once it is.
 *
 * @param url The URL of the resource.
 * @return The sound, to hand to [playSound].
 */
@JsFun(
    code = """
        (url) => {
            const context = (globalThis.appBuilderAudioContext ??= new AudioContext());
            const sound = { buffer: null, pending: false };
            sound.play = () => {
                if (!sound.buffer) { sound.pending = true; return; }
                if (context.state === 'suspended') context.resume();
                const source = context.createBufferSource();
                source.buffer = sound.buffer;
                source.connect(context.destination);
                source.start();
            };
            fetch(url)
                .then((response) => response.arrayBuffer())
                .then((data) => context.decodeAudioData(data))
                .then((buffer) => {
                    sound.buffer = buffer;
                    if (!sound.pending) return;
                    sound.pending = false;
                    sound.play();
                })
                .catch((error) => console.error('Unable to load sound ' + url, error));
            return sound;
        }
    """
)
private external fun createSound(url: String): JsAny

/**
 * Plays a Web Audio sound from its beginning, over the playbacks of the sound that have not ended.
 *
 * @param sound The sound to play.
 */
@JsFun(code = "(sound) => sound.play()")
private external fun playSound(sound: JsAny)

internal actual fun createSoundEffects(): SoundEffects = WebSoundEffects()
