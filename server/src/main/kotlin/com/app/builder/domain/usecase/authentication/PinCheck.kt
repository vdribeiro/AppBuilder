package com.app.builder.domain.usecase.authentication

/** The outcome of checking the PIN of an account. */
internal sealed interface PinCheck {
    /** The PIN is right. */
    data object Verified: PinCheck

    /**
     * The PIN is wrong.
     *
     * @property remainingAttempts The number of wrong PINs the account may still give before its PIN is locked.
     */
    data class Wrong(val remainingAttempts: Int): PinCheck

    /** The PIN is locked, by this wrong PIN or before it. */
    data object Locked: PinCheck

    /** It failed on the server's side. */
    data object Error: PinCheck
}
