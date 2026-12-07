package com.app.builder.core.hardware

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.serialization.Serializable
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.flow.StateHolder

/** The device hardware a user can switch on/off. */
@Serializable
enum class Hardware {
    NFC,
    CAMERA,
    AUDIO,
    LOCATION;

    /** Whether this hardware may be used: its client feature flag is on and the current user has not switched it off. */
    val enabled: Boolean
        get() = permits(clientFlags = ClientFlags.value, disabled = DisabledHardware.value)

    /**
     * Observes [enabled].
     *
     * @return A [Flow] emitting whether this hardware may be used, each time it changes.
     */
    fun observeEnabled(): Flow<Boolean> = combine(
        flow = ClientFlags.flow,
        flow2 = DisabledHardware.flow
    ) { flags, disabled ->
        permits(clientFlags = flags, disabled = disabled)
    }.distinctUntilChanged()

    /**
     * Returns whether this hardware may be used with the given flags and switched-off hardware.
     *
     * @param clientFlags The client feature flags to check this hardware's flag in.
     * @param disabled The hardware the user switched off.
     * @return `true` if this hardware's flag is on, and it is not in [disabled], `false` otherwise.
     */
    private fun permits(clientFlags: ClientFlags, disabled: Set<Hardware>): Boolean = when (this) {
        NFC -> clientFlags.nfc
        CAMERA -> clientFlags.camera
        AUDIO -> clientFlags.music
        LOCATION -> clientFlags.locationCapture
    } && this !in disabled
}

/** Holds the hardware the current user switched off on this device. */
object DisabledHardware: StateHolder<Set<Hardware>>(initialValue = emptySet())