package com.app.builder.domain.gateway.authentication

import com.app.builder.domain.account.Account
import com.app.builder.domain.user.User

/**
 * A user and its account, with a session salt and tokens.
 *
 * @property user The [User] domain model.
 * @property account The [Account] the session was opened with.
 * @property salt The random salt the session's verifier is derived with.
 * @property accessToken The JWT access token used for network authentication.
 * @property refreshToken The JWT refresh token used to renew the access token.
 */
data class UserSession(
    val user: User,
    val account: Account,
    val salt: String,
    val accessToken: String,
    val refreshToken: String
)