package com.app.builder.core.nfc

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.StateHolder
import com.app.builder.core.telemetry.Telemetry

/** Platform-agnostic NFC reader/writer controller intended to be extended by platform-specific implementations. */
open class NfcController {

    /** Observable state of the NFC session. */
    sealed interface State {
        /** No active scan or write session. */
        data object Idle: State
        /** Actively scanning for a tag to read. */
        data object Scanning: State
        /** Actively waiting for a tag to write to. */
        data object Writing: State
    }

    /** Outcome of a scan or write session that reached a tag. */
    sealed interface Result {
        /**
         * A tag was read.
         *
         * @property tag The tag that was read.
         */
        data class Read(val tag: NfcTag): Result
        /**
         * The records were written to a tag.
         *
         * @property id The serial number of the tag, or an empty string if the tag's type exposes none.
         * @property records The records written to the tag.
         */
        data class Written(val id: String, val records: List<NfcRecord>): Result
        /** A tag was detected but could not be read. */
        data object ReadFailed: Result
        /** A tag was detected but could not be written to. */
        data object WriteFailed: Result
    }

    /** Holds whether the current user left NFC on for this device. */
    object Switch: StateHolder<Boolean>(initialValue = true)

    /** If the nfc adapter is available on this device. */
    open val available: Boolean = false

    /** Backing state for [state]. */
    private val _state: MutableStateFlow<State> = MutableStateFlow(value = State.Idle)
    /** Observable state of the NFC session. */
    val state: StateFlow<State> = _state.asStateFlow()

    /** Scope observing whether NFC is enabled. */
    private val scope = CoroutineScope(context = SupervisorJob())

    init {
        scope.launch {
            enabledFlow
                .filter { !it }
                .collect { if (state.value != State.Idle) stop() }
        }
    }

    /** Stops the active scan or write session. Transitions to [State.Idle]. */
    fun stop() {
        runCatching {
            platformStop()
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Error stopping scan", throwable = it)
        }
        _state.update { State.Idle }
    }

    /**
     * Stops any active session and starts scanning for a tag to read. Transitions to [State.Scanning].
     *
     * @param dispatch Whether the read tag is sent to the [TagProvider].
     * @param onResult Invoked once with the outcome if the session reaches a tag.
     */
    fun read(dispatch: Boolean, onResult: (Result) -> Unit) {
        runCatching {
            if (!enabled || !available) return@runCatching stop()
            stop()
            platformRead(dispatch = dispatch, onResult = onResult)
            _state.update { State.Scanning }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Error starting read", throwable = it)
            stop()
        }
    }

    /**
     * Stops any active session and starts scanning for a tag to write [records] to. Transitions to [State.Writing].
     *
     * @param records The records to write to the tag.
     * @param onResult Invoked once with the outcome if the session reaches a tag.
     */
    fun write(records: List<NfcRecord>, onResult: (Result) -> Unit) {
        runCatching {
            if (!enabled || !available) return@runCatching stop()
            stop()
            platformWrite(records = records, onResult = onResult)
            _state.update { State.Writing }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Error starting write", throwable = it)
            stop()
        }
    }

    /** Stops the platform scan or write session. */
    protected open fun platformStop() {}

    /**
     * Starts the platform scan session.
     *
     * @param dispatch Whether the read tag is sent to the [TagProvider].
     * @param onResult Invoked once with the outcome if the session reaches a tag.
     */
    protected open fun platformRead(dispatch: Boolean, onResult: (Result) -> Unit) {}

    /**
     * Starts the platform write session for [records].
     *
     * @param records The records to write to the tag.
     * @param onResult Invoked once with the outcome if the session reaches a tag.
     */
    protected open fun platformWrite(records: List<NfcRecord>, onResult: (Result) -> Unit) {}

    companion object {
        private const val TAG = "NfcController"

        /** Whether NFC may be used: the `nfc` client feature flag is on and [Switch] is on. */
        val enabled: Boolean
            get() = ClientFlags.value.nfc && Switch.value

        /** Emits [enabled], each time it changes. */
        val enabledFlow: Flow<Boolean> = combine(flow = ClientFlags.flow, flow2 = Switch.flow) { flags, on ->
            flags.nfc && on
        }.distinctUntilChanged()

        /** The [NfcController] singleton. */
        internal val instance: NfcController by lazy {
            runCatching {
                createNfcController().also { Telemetry.info(tag = TAG, message = "NFC controller created") }
            }.onFailure {
                Telemetry.error(tag = TAG, message = "Unable to create NFC controller", throwable = it)
            }.getOrDefault(defaultValue = NfcController())
        }
    }
}

/**
 * Creates a platform-specific [NfcController] instance.
 *
 * @return A new [NfcController] ready to receive commands.
 */
internal expect fun createNfcController(): NfcController
