package com.app.builder.domain.account

import kotlinx.serialization.Serializable

/** The ways an account can log in. */
@Serializable
enum class LoginMethod {
    /** With the username and the password of the account. */
    PASSWORD,
    /** With the NFC tag of the account. */
    TAG
}
