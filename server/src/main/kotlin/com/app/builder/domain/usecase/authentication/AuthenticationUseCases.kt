package com.app.builder.domain.usecase.authentication

import kotlin.uuid.Uuid
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.account.TagLoginTier
import com.app.builder.domain.authentication.Authentication
import com.app.builder.domain.authentication.BearerToken
import com.app.builder.domain.authentication.PasswordChange
import com.app.builder.domain.authentication.PinChange
import com.app.builder.domain.authentication.RegistrationForm
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.authentication.TemporaryPasswordChange
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.usecase.Outcome

/** Defines the business workflows for user registration, login, and session management. */
interface AuthenticationUseCases {

    /**
     * Creates the account of a submitted [registrationForm], storing its user too when it doesn't exist yet. An existing user is left unchanged. No session is created for the new account.
     *
     * @param registrationForm The registration details.
     * @return [RegisterOutcome.Success] when created, [RegisterOutcome.InvalidPassword] when the password is blank, shorter than [ServerConfigs.minPasswordLength] or longer than 72 bytes, or the other [RegisterOutcome] telling why it wasn't.
     */
    suspend fun register(registrationForm: RegistrationForm): RegisterOutcome

    /**
     * Authenticates a user using their unique [credentials], opening a new session.
     * Failed logins are counted per username, and a username that reaches [ServerConfigs.maxLoginAttempts] is refused for [ServerConfigs.loginLockDuration], even with the right password. A right password clears the count.
     * A temporary password set by [resetPassword] opens no session: it is refused once expired, and asks for its replacement with [changeTemporaryPassword] before that.
     * An account without [LoginMethod.PASSWORD] among its login methods opens no session either.
     *
     * @param credentials The user's login credentials.
     * @return [LoginOutcome.Success] with the [Authentication], or the [LoginOutcome] telling why the login failed.
     */
    suspend fun login(credentials: UserCredentials): LoginOutcome

    /**
     * Authenticates a user with the tag of its account, opening a new session like [login] does. An account without [LoginMethod.TAG] among its login methods is rejected.
     * The login also needs the PIN of the account when its minimum tier is [TagLoginTier.PIN] or it has a PIN set.
     * Wrong PINs are counted per account, and an account that reaches [ServerConfigs.maxPinAttempts] is refused every login with its tag until it logs in with its password. Any successful login clears the count.
     * While [ServerFlags.registeredCodes], an account that has registered codes logging in to it is rejected unless the tag is one of them and, when it stays in a place, it was tapped there.
     *
     * @param tagLogin The user, the secret of the tag, the PIN, if any, and the serial number of the tag and the place it was tapped in, if known.
     * @return [TagLoginOutcome.Success] with the [Authentication], or the [TagLoginOutcome] telling why the login failed.
     */
    suspend fun loginWithTag(tagLogin: TagLogin): TagLoginOutcome

    /**
     * Creates a new tag secret for the account of the user with [userUuid], replacing the previous one, whose tag stops working.
     *
     * @param userUuid The UUID of the user the account belongs to.
     * @return [Outcome.Success] with the secret to store on the tag, [Outcome.NotFound] when the account doesn't exist, [Outcome.Conflict] when it has no [LoginMethod.TAG] among its login methods, or [Outcome.Error] when the operation failed.
     */
    suspend fun createTag(userUuid: Uuid): Outcome<String>

    /**
     * Removes the tag secret of the account of the user with [userUuid], so that its tag stops working, together with its PIN.
     *
     * @param userUuid The UUID of the user the account belongs to.
     * @return [Outcome.Success] when removed or there was none, [Outcome.NotFound] when the account doesn't exist, or [Outcome.Error] when the operation failed.
     */
    suspend fun deleteTag(userUuid: Uuid): Outcome<Unit>

    /**
     * Sets or removes the PIN of the account the session of a submitted [pinChange] belongs to, and clears its wrong PINs.
     * An account that has a PIN proves the change with it, which counts towards [ServerConfigs.maxPinAttempts] like the PIN of [loginWithTag] does. An account without a PIN sets its first one without proof.
     *
     * @param pinChange The refresh token of the session, the current PIN, and the new PIN, or `null` to remove it.
     * @return [PinChangeOutcome.Success] with the UUID of the user the account belongs to, or the [PinChangeOutcome] telling why it wasn't changed. A PIN that isn't [TagLogin.PIN_LENGTH] digits, a PIN for an account without a tag, or its removal while the minimum tier of the account is [TagLoginTier.PIN], is refused.
     */
    suspend fun changePin(pinChange: PinChange): PinChangeOutcome

    /**
     * Invalidates the session associated with [refreshToken].
     *
     * @param refreshToken The refresh token identifying the session to terminate.
     * @return [Outcome.Success] with the UUID of the user the session belonged to, [Outcome.Rejected] when no session matches, or [Outcome.Error] when the operation failed.
     */
    suspend fun logout(refreshToken: String): Outcome<Uuid>

    /**
     * Issues a new access token using a valid [refreshToken], rotating it in the process.
     * The session of a disabled account never expires later than [ServerConfigs.deletedAccountSessionValidity] after the account was disabled.
     *
     * @param refreshToken The long-lived token previously issued during login.
     * @return [Outcome.Success] with a fresh [BearerToken] pair, [Outcome.Rejected] when the refresh token is unknown or expired, or the account was disabled longer ago than [ServerConfigs.deletedAccountSessionValidity], or [Outcome.Error] when the operation failed.
     */
    suspend fun refreshTokens(refreshToken: String): Outcome<BearerToken>

    /**
     * Changes the password of the account the session of a submitted [passwordChange] belongs to, and invalidates every other session of that account.
     * A session that gives [ServerConfigs.maxPasswordAttempts] wrong current passwords without a successful change in between is ended.
     *
     * @param passwordChange The refresh token of the session, the current password and the new one.
     * @return [PasswordChangeOutcome.Success] with the UUID of the user the account belongs to, [PasswordChangeOutcome.InvalidPassword] when the current password is wrong, with the attempts left, or the new one is blank, shorter than [ServerConfigs.minPasswordLength] or longer than 72 bytes, or the other [PasswordChangeOutcome] telling why it wasn't changed.
     */
    suspend fun changePassword(passwordChange: PasswordChange): PasswordChangeOutcome

    /**
     * Replaces the password of the account of the user with [userUuid] with a generated temporary password, valid for [ServerConfigs.temporaryPasswordValidity].
     * Ends every session of the account, removes its tag and PIN, and clears the failed logins of its username.
     *
     * @param userUuid The UUID of the user the account belongs to.
     * @return [PasswordResetOutcome.Success] with the temporary password, [PasswordResetOutcome.NotAllowed] when the account has no [LoginMethod.PASSWORD] among its login methods, or the [PasswordResetOutcome] telling why it wasn't reset.
     */
    suspend fun resetPassword(userUuid: Uuid): PasswordResetOutcome

    /**
     * Replaces the PIN of the account of the user with [userUuid] with a generated temporary PIN of [TagLogin.PIN_LENGTH] digits, and clears its wrong PINs.
     *
     * @param userUuid The UUID of the user the account belongs to.
     * @return [PinResetOutcome.Success] with the temporary PIN, [PinResetOutcome.NoTag] when the account has no tag, or the [PinResetOutcome] telling why it wasn't reset.
     */
    suspend fun resetPin(userUuid: Uuid): PinResetOutcome

    /**
     * Replaces the temporary password of an account with one chosen by the user, without a session. No session is opened.
     * A wrong temporary password counts as a failed login of the username, and a locked username is refused.
     *
     * @param temporaryPasswordChange The username, the temporary password and the new one.
     * @return [TemporaryPasswordChangeOutcome.Success] with the UUID of the user the account belongs to, [TemporaryPasswordChangeOutcome.InvalidPassword] when the new password is blank, shorter than [ServerConfigs.minPasswordLength] or longer than 72 bytes, or the other [TemporaryPasswordChangeOutcome] telling why it wasn't replaced.
     */
    suspend fun changeTemporaryPassword(temporaryPasswordChange: TemporaryPasswordChange): TemporaryPasswordChangeOutcome
}
