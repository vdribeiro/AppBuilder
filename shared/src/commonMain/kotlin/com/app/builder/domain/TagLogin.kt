package com.app.builder.domain

import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

/**
 * A login with the tag of an account.
 *
 * @property userUuid The unique identifier of the user the account belongs to.
 * @property secret The secret stored on the tag.
 * @property pin The PIN of the account, or `null` when none was given.
 */
@Serializable
data class TagLogin(
    val userUuid: Uuid,
    val secret: String,
    val pin: String? = null
) {
    /**
     * Returns a string representation of the login with the secret and the PIN masked.
     *
     * @return A sanitized string excluding the raw secret and PIN values.
     */
    override fun toString(): String =
        "TagLogin(userUuid=$userUuid, secret=********, pin=${pin?.let { "********" }})"

    companion object {
        /** The number of digits of a PIN. */
        const val PIN_LENGTH = 6
    }
}
