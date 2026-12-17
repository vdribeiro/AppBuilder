package com.app.builder.domain.authentication

import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable

/**
 * A login with the tag of an account.
 *
 * @property userUuid The unique identifier of the user the account belongs to.
 * @property secret The secret stored on the tag.
 * @property pin The PIN of the account, or `null` when none was given.
 * @property identifier The serial number of the tag that was tapped, or `null` when it is unknown.
 * @property latitude The latitude in degrees of the place the tag was tapped in, or `null` when it is unknown.
 * @property longitude The longitude in degrees of the place the tag was tapped in, or `null` when it is unknown.
 */
@Serializable
data class TagLogin(
    val userUuid: Uuid,
    val secret: String,
    val pin: String? = null,
    val identifier: String? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    /**
     * Returns a string representation of the login with the secret and the PIN masked.
     *
     * @return A sanitized string excluding the raw secret and PIN values.
     */
    override fun toString(): String = "TagLogin(userUuid=$userUuid, secret=********, pin=${pin?.let { "********" }})"

    companion object {
        /** The number of digits of a PIN. */
        const val PIN_LENGTH = 6
    }
}
