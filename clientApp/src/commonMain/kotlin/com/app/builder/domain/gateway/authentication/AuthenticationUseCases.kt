package com.app.builder.domain.gateway.authentication

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import com.app.builder.core.config.ServerConfigs
import com.app.builder.domain.account.Account
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.user.User

/** Defines the core contract for managing user authentication. */
interface AuthenticationUseCases {

    /**
     * Observes the active user session.
     * Emits the authenticated user, or null if no user is authenticated or the session expires.
     *
     * @return A [Flow] emitting the user or null.
     */
    fun observeCurrentUser(): Flow<User?>

    /**
     * Observes the account of the active user session.
     * Emits the authenticated user's account, or null if no user is authenticated or the session expires.
     *
     * @return A [Flow] emitting the account or null.
     */
    fun observeCurrentAccount(): Flow<Account?>

    /**
     * Observes whether the server refused the session of the active user.
     *
     * @return A [Flow] emitting `true` while the session is expired, and `false` otherwise or when no user is authenticated.
     */
    fun observeSessionExpired(): Flow<Boolean>

    /**
     * Authenticates a user using their unique [credentials].
     * When the server gives no answer, the credentials are checked against the session stored on the device, unless the stored account can't log in with a password.
     *
     * @param credentials The user's login credentials.
     * @return [LoginResult.Success] with the authenticated [User], or why the login failed.
     */
    suspend fun login(credentials: UserCredentials): LoginResult

    /**
     * Authenticates a user with the tag of its account.
     * When the server gives no answer, the tag and its PIN are checked against the session stored on the device by the last login with that tag, unless the stored account can't log in with a tag.
     * Wrong PINs given without a connection are counted, and the device forgets the tag once they reach [ServerConfigs.maxPinAttempts].
     * A tag that fails the check of the registered codes logging in to the account is refused, by the server or, without a connection, against the registered codes stored on this device.
     *
     * @param tagLogin The user, the secret of the tag, the PIN, if any, and the serial number of the tag and the place it was tapped in, if known.
     * @return [LoginResult.Success] with the authenticated [User], [LoginResult.PinRefused] when the PIN is missing, wrong or not set, or why the login failed.
     */
    suspend fun loginWithTag(tagLogin: TagLogin): LoginResult

    /**
     * Replaces the temporary password of an account, set by a password reset, with one chosen by the user, which requires a connection, then logs in with it.
     *
     * @param credentials The username and the temporary password.
     * @param newPassword The password to change to.
     * @return [LoginResult.Success] with the authenticated [User], [LoginResult.PasswordRefused] when the server refused the new password, or why the password wasn't replaced or the login failed.
     */
    suspend fun changeTemporaryPassword(credentials: UserCredentials, newPassword: String): LoginResult

    /**
     * Executes the session termination workflow.
     *
     * @param userUuid The unique identifier of the user to log out.
     */
    suspend fun logout(userUuid: Uuid)

    /**
     * Changes the password of a user's account, which requires a connection, and ends the account's sessions on other devices.
     * When the session's previous verifier can't be cleared after the change, the local session is deleted.
     *
     * @param userUuid The unique identifier of the user whose password to change.
     * @param currentPassword The current password of the account.
     * @param newPassword The password to change to.
     * @return [PasswordResult.Success] when the password was changed, or why it wasn't.
     */
    suspend fun changePassword(userUuid: Uuid, currentPassword: String, newPassword: String): PasswordResult<Unit>

    /**
     * Sets or removes the PIN of a user's account, which requires a connection.
     * The tag verifiers stored on this device are deleted, so the next login with the tag needs a connection, and a sync of the account is requested.
     *
     * @param userUuid The unique identifier of the user whose PIN to change.
     * @param currentPin The current PIN of the account, which proves the change, or `null` when the account has no PIN.
     * @param pin The PIN to change to, or `null` to remove it.
     * @return [PinResult.Success] when the PIN was changed, or why it wasn't.
     */
    suspend fun changePin(userUuid: Uuid, currentPin: String?, pin: String?): PinResult
}
