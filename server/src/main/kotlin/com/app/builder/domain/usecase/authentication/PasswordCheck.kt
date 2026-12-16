package com.app.builder.domain.usecase.authentication

/** The outcome of checking the password of the account a session belongs to. */
internal sealed interface PasswordCheck {
    /** The password is right. */
    data object Verified: PasswordCheck

    /**
     * The password is wrong.
     *
     * @property remainingAttempts The number of wrong passwords the session may still give before it is ended.
     */
    data class Wrong(val remainingAttempts: Int): PasswordCheck

    /** The session is ended, by this wrong password or before it. */
    data object Ended: PasswordCheck

    /** It failed on the server's side. */
    data object Error: PasswordCheck
}
