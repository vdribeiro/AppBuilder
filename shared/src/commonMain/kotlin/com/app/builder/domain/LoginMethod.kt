package com.app.builder.domain

import kotlinx.serialization.Serializable

/** The ways an account can log in. */
@Serializable
enum class LoginMethod {
    /** With the username and the password of the account. */
    PASSWORD,
    /** With the NFC tag of the account. */
    TAG
}
