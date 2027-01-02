package com.app.builder.domain.gateway.authentication

import io.ktor.client.plugins.auth.providers.BearerTokens
import com.app.builder.core.security.decrypt
import com.app.builder.core.security.deriveKey
import com.app.builder.core.security.encrypt
import com.app.builder.data.database.AccountSchema
import com.app.builder.data.database.SessionSchema
import com.app.builder.data.database.UserSchema
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.account.Account
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.authentication.Authentication
import com.app.builder.domain.authentication.BearerToken
import com.app.builder.domain.authentication.TemporaryPasswordChange
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.permission.Permissions
import com.app.builder.domain.user.User

/**
 * Maps a [UserSchema] entity to a [User] domain model.
 *
 * @return The corresponding [User] instance.
 */
fun UserSchema.toUser(): User = User(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    name = name,
    avatar = avatar,
)

/**
 * Maps a [User] domain model to a [UserSchema] entity.
 *
 * @return The corresponding [UserSchema] instance.
 */
fun User.toUserSchema(): UserSchema = UserSchema(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    name = name,
    avatar = avatar,
)

/**
 * Maps an [AccountSchema] entity to an [Account] domain model.
 *
 * @return The corresponding [Account] instance.
 */
fun AccountSchema.toAccount(): Account = Account(
    userUuid = userUuid,
    modifiedAt = modifiedAt,
    deletedAt = deletedAt,
    username = username,
    permissions = decode<Permissions>(value = permissions).orEmpty(),
    loginMethods = decode<Set<LoginMethod>>(value = loginMethods).orEmpty(),
    minTagLoginTier = minTagLoginTier,
    tagCreatedAt = tagCreatedAt,
    pinSetAt = pinSetAt,
)

/**
 * Maps an [Account] domain model to an [AccountSchema] entity.
 *
 * @return The corresponding [AccountSchema] instance.
 */
fun Account.toAccountSchema(): AccountSchema = AccountSchema(
    userUuid = userUuid,
    modifiedAt = modifiedAt,
    deletedAt = deletedAt,
    username = username,
    permissions = encode(value = permissions).orEmpty(),
    loginMethods = encode(value = loginMethods).orEmpty(),
    minTagLoginTier = minTagLoginTier,
    tagCreatedAt = tagCreatedAt,
    pinSetAt = pinSetAt,
)

/**
 * Maps a [UserSession] to a [SessionSchema] without verifiers.
 *
 * @return The corresponding [SessionSchema] instance.
 */
fun UserSession.toSessionSchema(): SessionSchema = SessionSchema(
    userUuid = user.uuid,
    username = account.username,
    salt = salt,
    verifier = null,
    accessToken = accessToken,
    refreshToken = refreshToken,
    expiredAt = null,
    tagVerifier = null,
    tagPinVerifier = null,
    tagAttempts = 0
)

/**
 * Maps a [SessionSchema] entity to a [BearerToken] domain model.
 *
 * @return The corresponding [BearerToken] instance.
 */
fun SessionSchema.toBearerToken(): BearerToken = BearerToken(
    accessToken = accessToken,
    refreshToken = refreshToken
)

/**
 * Encrypts a [BearerToken].
 *
 * @return The encrypted [BearerToken], or `null` if encryption failed.
 */
suspend fun BearerToken.encrypt(): BearerToken? {
    val accessToken = encrypt(content = accessToken)
    if (accessToken.isNullOrBlank()) return null
    val refreshToken = encrypt(content = refreshToken)
    if (refreshToken.isNullOrBlank()) return null
    return BearerToken(
        accessToken = accessToken,
        refreshToken = refreshToken
    )
}

/**
 * Decrypts a [BearerToken].
 *
 * @return The decrypted [BearerToken], or `null` if decryption failed.
 */
suspend fun BearerToken.decrypt(): BearerToken? {
    val accessToken = decrypt(content = accessToken)
    if (accessToken.isNullOrBlank()) return null
    val refreshToken = decrypt(content = refreshToken)
    if (refreshToken.isNullOrBlank()) return null
    return BearerToken(
        accessToken = accessToken,
        refreshToken = refreshToken
    )
}

/**
 * Maps a [BearerToken] domain model to [BearerTokens].
 *
 * @return The corresponding [BearerTokens] instance.
 */
fun BearerToken.toBearerTokens(): BearerTokens = BearerTokens(
    accessToken = accessToken,
    refreshToken = refreshToken
)

/**
 * Derives the verifier for these [UserCredentials].
 *
 * @param salt The random salt to derive with.
 * @return The derived verifier, or `null` if derivation failed.
 */
suspend fun UserCredentials.deriveVerifier(salt: String): String? =
    deriveKey(password = password, salt = salt)?.takeIf { it.isNotBlank() }

/**
 * Maps a successful [Authentication] to a [UserSession].
 *
 * @param salt The salt of the session.
 * @param bearer The encrypted access and refresh tokens.
 * @return The corresponding [UserSession] instance.
 */
fun Authentication.toUserSession(salt: String, bearer: BearerToken): UserSession = UserSession(
    user = user,
    account = account,
    salt = salt,
    accessToken = bearer.accessToken,
    refreshToken = bearer.refreshToken
)

/**
 * Maps [UserCredentials] holding a temporary password to the [TemporaryPasswordChange] that replaces it.
 *
 * @param newPassword The password that replaces the temporary one.
 * @return The corresponding [TemporaryPasswordChange] instance.
 */
fun UserCredentials.toTemporaryPasswordChange(newPassword: String): TemporaryPasswordChange = TemporaryPasswordChange(
    username = username,
    temporaryPassword = password,
    newPassword = newPassword
)
