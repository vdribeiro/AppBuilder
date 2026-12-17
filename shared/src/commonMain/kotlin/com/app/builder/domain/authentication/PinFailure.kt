package com.app.builder.domain.authentication

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import com.app.builder.domain.account.TagLoginTier

/** Why the server refused a PIN. */
@Serializable
sealed interface PinFailure {

    /** The login needs the PIN of the account and none was given. */
    @Serializable
    @SerialName(value = "required")
    data object Required: PinFailure

    /** The login needs a PIN and the account has none set. */
    @Serializable
    @SerialName(value = "not_set")
    data object NotSet: PinFailure

    /** A PIN can't be set while the account has no tag. */
    @Serializable
    @SerialName(value = "no_tag")
    data object NoTag: PinFailure

    /** The new PIN is not [TagLogin.PIN_LENGTH] digits. */
    @Serializable
    @SerialName(value = "invalid")
    data object Invalid: PinFailure

    /** The PIN can't be removed while the minimum tier of the account is [TagLoginTier.PIN]. */
    @Serializable
    @SerialName(value = "required_by_tier")
    data object RequiredByTier: PinFailure

    /**
     * The PIN is wrong.
     *
     * @property remainingAttempts The number of wrong PINs the account may still give before its tag login is locked.
     */
    @Serializable
    @SerialName(value = "wrong_pin")
    data class WrongPin(val remainingAttempts: Int): PinFailure
}
