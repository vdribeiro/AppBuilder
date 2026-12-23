package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration
import kotlin.time.measureTime
import kotlin.uuid.Uuid
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.now
import com.app.builder.core.platform.OS
import com.app.builder.core.security.uuid
import com.app.builder.data.http.Header
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.URL
import com.app.builder.data.http.post
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.authentication.Authentication
import com.app.builder.domain.authentication.PasswordChange
import com.app.builder.domain.authentication.PasswordFailure
import com.app.builder.domain.authentication.PinChange
import com.app.builder.domain.authentication.PinFailure
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.authentication.TemporaryPasswordChange
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.devicetoken.DeviceToken
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.notification.getEntityNotifications
import com.app.builder.domain.user.User
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet

class AuthenticationTest: TestCase() {

    /** Lets the accounts of [FakeData.user] and [FakeData.adminUser] log in with a tag too. */
    private suspend fun allowTags() {
        val accountUseCases = dependency.get().useCases.accountUseCases
        listOf(FakeData.account, FakeData.adminAccount).forEach {
            assertEquals(expected = Outcome.Success(data = Unit), actual = accountUseCases.upsertAccount(account = it.copy(loginMethods = setOf(LoginMethod.PASSWORD, LoginMethod.TAG), modifiedAt = now())))
        }
    }

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(authentication = true, users = true, accounts = true) }
    }

    /** Verifies that registering with a valid form responds with the created account and no session tokens, and rejects malformed requests. */
    @Test
    fun register() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val form = FakeData.registrationForm(username = "new_user", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly))

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = HttpRequest(url = URL.Register), body = "No form").status)
        val response = client.post(request = HttpRequest(url = URL.Register), body = form)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = form.account, actual = response.body<Account>().unstamped())
        assertFalse(actual = response.bodyAsText().contains(other = "accessToken"))
        assertFalse(actual = response.bodyAsText().contains(other = "refreshToken"))

        val user = client.ktorGet(urlString = "${URL.Users.path}/${form.user.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = user.status)
        assertEquals(expected = form.user, actual = user.body<User>().unstamped())
        assertEquals(expected = HttpStatusCode.OK, actual = createClient(token = null).post(request = HttpRequest(url = URL.Login), body = form.credentials).status)
    }

    /** Verifies that registering an account whose user UUID differs from the form's user is rejected. */
    @Test
    fun registerWithMismatchedUser() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val form = FakeData.registrationForm(username = "mismatched_user", permissions = emptyMap())

        val response = client.post(request = HttpRequest(url = URL.Register), body = form.copy(account = form.account.copy(userUuid = uuid())))
        assertEquals(expected = HttpStatusCode.BadRequest, actual = response.status)
    }

    /** Verifies that registering an account with an empty, blank, too short or too long password is rejected with the reason in the body. */
    @Test
    fun registerRejectsInvalidPassword() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val form = FakeData.registrationForm(username = "invalid_password", permissions = emptyMap())

        val minLength = ServerConfigs.value.minPasswordLength
        mapOf(
            "" to PasswordFailure.TooShort(minLength = minLength),
            " ".repeat(n = minLength) to PasswordFailure.TooShort(minLength = minLength),
            "a".repeat(n = minLength - 1) to PasswordFailure.TooShort(minLength = minLength),
            "a".repeat(n = 73) to PasswordFailure.TooLong
        ).forEach { [password, failure] ->
            val response = client.post(request = HttpRequest(url = URL.Register), body = form.copy(password = password))
            assertEquals(expected = HttpStatusCode.BadRequest, actual = response.status)
            assertEquals(expected = failure, actual = response.body<PasswordFailure>().unstamped())
        }
    }

    /** Verifies that registering is rejected when the user already has an account or the username is taken. */
    @Test
    fun registerConflicts() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.Conflict, actual = client.post(request = HttpRequest(url = URL.Register), body = FakeData.registrationForm).status)
        val takenUsername = FakeData.registrationForm(username = FakeData.account.username, permissions = emptyMap())
        assertEquals(expected = HttpStatusCode.Conflict, actual = client.post(request = HttpRequest(url = URL.Register), body = takenUsername).status)
    }

    /** Verifies that registering an account for an existing user leaves the stored user unchanged. */
    @Test
    fun registerKeepsExistingUser() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val form = FakeData.registrationForm(username = "existing_user", permissions = emptyMap())
        val existingUser = form.user.copy(name = "Existing")
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Users), body = existingUser).status)

        val response = client.post(request = HttpRequest(url = URL.Register), body = form.copy(user = form.user.copy(name = "Overwritten")))
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = existingUser, actual = client.ktorGet(urlString = "${URL.Users.path}/${form.user.uuid}").body<User>().unstamped())
    }

    /** Verifies that registering an account with an action its permission type does not have, or in a scope the action cannot be granted in, answers 400 and stores no user. */
    @Test
    fun registerRejectsPermissionsThatCannotBeGranted() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        listOf(
            mapOf(PermissionType.PUSH to mapOf(PermissionAction.READ to PermissionScope.ALL)),
            mapOf(PermissionType.MATERIAL to mapOf(PermissionAction.READ to PermissionScope.MINE))
        ).forEach {
            val form = FakeData.registrationForm(username = "ungrantable_user", permissions = it)
            assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = HttpRequest(url = URL.Register), body = form).status, message = "$it")
            assertEquals(expected = HttpStatusCode.NotFound, actual = client.ktorGet(urlString = "${URL.Users.path}/${form.user.uuid}").status, message = "$it")
        }
    }

    /** Verifies that registering requires the account create permission, even for a user granted every user action. */
    @Test
    fun registerWithoutAccountWritePermission() = runServerTest {
        installRouting()
        val form = FakeData.registrationForm(username = "another_user", permissions = emptyMap())

        // FakeData.account only reads accounts.
        val client = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = HttpRequest(url = URL.Register), body = form).status)

        val userWriter = seedUser(registrationForm = FakeData.registrationForm(username = "user_writer", permissions = mapOf(PermissionType.USER to PermissionType.USER.full)))
        val userWriterClient = createClient(token = userWriter.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userWriterClient.post(request = HttpRequest(url = URL.Register), body = form).status)
    }

    /** Verifies that logging in with valid credentials succeeds and rejects malformed requests. */
    @Test
    fun login() = runServerTest {
        installRouting()
        val client = createClient(token = null)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = HttpRequest(url = URL.Login), body = "No credentials").status)
        val response = client.post(
            request = HttpRequest(url = URL.Login),
            body = FakeData.adminCredentials
        )
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        val authentication = response.body<Authentication>()
        assertEquals(expected = FakeData.adminUser, actual = authentication.user)
        assertEquals(expected = FakeData.adminAccount, actual = authentication.account)
    }

    /** Verifies that logging in with a disabled account is refused with 403 Forbidden, while a wrong password for it still gets 401 Unauthorized. */
    @Test
    fun loginWithDisabledAccount() = runServerTest {
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = FakeData.account.copy(deletedAt = now())).status)

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = HttpRequest(url = URL.Login), body = FakeData.credentials).status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Login), body = UserCredentials(username = FakeData.credentials.username, password = "wrong_password")).status)
    }

    /** Verifies that logging out rejects an invalid refresh token and succeeds with a valid one. */
    @Test
    fun logout() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val refreshToken = adminBearerToken.refreshToken

        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Logout), body = "invalid_refresh_token").status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Logout), body = refreshToken).status)
    }

    /** Verifies that logging out removes the registration of the device that logged out, and keeps the user's other devices. */
    @Test
    fun logoutRemovesTheDeviceToken() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val deviceTokenUseCases = dependency.get().useCases.deviceTokenUseCases
        val userUuid = FakeData.adminUser.uuid
        val phone = DeviceToken(deviceUuid = uuid(), token = "phone", os = OS.Android)
        val tablet = DeviceToken(deviceUuid = uuid(), token = "tablet", os = OS.Android)
        deviceTokenUseCases.registerToken(userUuid = userUuid, registration = phone)
        deviceTokenUseCases.registerToken(userUuid = userUuid, registration = tablet)

        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Logout, headerMap = mapOf(Header.DeviceUuid to phone.deviceUuid.toString())), body = adminBearerToken.refreshToken).status)

        assertEquals(expected = listOf("tablet"), actual = deviceTokenUseCases.getTokens(userUuid = userUuid).successData().map { it.token })
    }

    /** Verifies that refreshing tokens rejects an invalid refresh token and succeeds with a valid one. */
    @Test
    fun refreshToken() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val refreshToken = adminBearerToken.refreshToken

        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.RefreshTokens), body = "invalid_refresh_token").status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.RefreshTokens), body = refreshToken).status)
    }

    /** Verifies that refreshing tokens with an existing but expired session deletes it and rejects the request. */
    @Test
    fun refreshTokenWithExpiredSession() = runServerTest {
        installRouting()
        ServerConfigs.set { it.copy(refreshTokenValidity = -1_000L) }
        val expiredAuth = seedUser(registrationForm = FakeData.registrationForm(username = "expired_session_user", permissions = emptyMap()))

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.RefreshTokens), body = expiredAuth.bearer.refreshToken).status)
    }

    /** Verifies that a refresh token consumed by logout can no longer be used to refresh tokens. */
    @Test
    fun refreshTokenAfterLogoutFails() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val refreshToken = adminBearerToken.refreshToken

        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Logout), body = refreshToken).status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.RefreshTokens), body = refreshToken).status)
    }

    /** Verifies that changing the password rejects malformed requests, an invalid refresh token and a wrong current password, the last with the attempts left in the body, and succeeds with the session's refresh token and the current password, after which only the new password logs in. */
    @Test
    fun changePassword() = runServerTest {
        installRouting()
        val client = createClient(token = null)
        val form = FakeData.registrationForm(username = "change_password_user", permissions = emptyMap())
        val session = seedUser(registrationForm = form)
        val passwordChange = PasswordChange(refreshToken = session.bearer.refreshToken, currentPassword = form.password, newPassword = "new_password")

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = HttpRequest(url = URL.ChangePassword), body = "No password change").status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.ChangePassword), body = passwordChange.copy(refreshToken = "invalid_refresh_token")).status)
        val wrongPassword = client.post(request = HttpRequest(url = URL.ChangePassword), body = passwordChange.copy(currentPassword = "wrong_password"))
        assertEquals(expected = HttpStatusCode.BadRequest, actual = wrongPassword.status)
        assertEquals(expected = PasswordFailure.WrongPassword(remainingAttempts = ServerConfigs.value.maxPasswordAttempts - 1), actual = wrongPassword.body<PasswordFailure>().unstamped())

        val response = client.post(request = HttpRequest(url = URL.ChangePassword), body = passwordChange)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = form.user.uuid, actual = response.body<Uuid>().unstamped())

        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Login), body = form.credentials).status)
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = client.post(request = HttpRequest(url = URL.Login), body = UserCredentials(username = form.account.username, password = passwordChange.newPassword)).status
        )
    }

    /** Verifies that a user with the account edit permission resets another user's password, receiving the temporary password, which asks for its replacement at login, and that the replaced password logs in. */
    @Test
    fun resetAndSetPassword() = runServerTest {
        installRouting()
        val client = createClient(token = null)
        val adminClient = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = adminClient.post(request = HttpRequest(url = URL.ResetPassword), body = "not a uuid").status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = adminClient.post(request = HttpRequest(url = URL.ResetPassword), body = uuid().toString()).status)

        val reset = adminClient.post(request = HttpRequest(url = URL.ResetPassword), body = FakeData.user.uuid.toString())
        assertEquals(expected = HttpStatusCode.OK, actual = reset.status)
        val temporaryPassword = reset.bodyAsText()

        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.RefreshTokens), body = bearerToken.refreshToken).status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Login), body = FakeData.credentials).status)
        val temporaryCredentials = UserCredentials(username = FakeData.credentials.username, password = temporaryPassword)
        assertEquals(expected = HttpStatusCode.Conflict, actual = client.post(request = HttpRequest(url = URL.Login), body = temporaryCredentials).status)

        val change = TemporaryPasswordChange(username = FakeData.credentials.username, temporaryPassword = temporaryPassword, newPassword = "a_new_password")
        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = HttpRequest(url = URL.SetPassword), body = "No change").status)
        val refused = client.post(request = HttpRequest(url = URL.SetPassword), body = change.copy(newPassword = "short"))
        assertEquals(expected = HttpStatusCode.BadRequest, actual = refused.status)
        assertEquals(expected = PasswordFailure.TooShort(minLength = ServerConfigs.value.minPasswordLength), actual = refused.body<PasswordFailure>().unstamped())
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.SetPassword), body = change.copy(temporaryPassword = "wrong_password")).status)

        val set = client.post(request = HttpRequest(url = URL.SetPassword), body = change)
        assertEquals(expected = HttpStatusCode.OK, actual = set.status)
        assertEquals(expected = FakeData.user.uuid, actual = set.body<Uuid>().unstamped())
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Login), body = UserCredentials(username = FakeData.credentials.username, password = change.newPassword)).status)
    }

    /** Verifies that resetting a password needs the account edit permission, and is refused on the own account even with it. */
    @Test
    fun resetPasswordRefusals() = runServerTest {
        installRouting()

        // FakeData.account only reads accounts.
        assertEquals(expected = HttpStatusCode.Forbidden, actual = createClient(token = bearerToken.accessToken).post(request = HttpRequest(url = URL.ResetPassword), body = FakeData.adminUser.uuid.toString()).status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = createClient(token = null).post(request = HttpRequest(url = URL.ResetPassword), body = FakeData.user.uuid.toString()).status)

        val accountWriter = seedUser(registrationForm = FakeData.registrationForm(username = "account_writer", permissions = mapOf(PermissionType.ACCOUNT to PermissionType.ACCOUNT.full)))
        val writerClient = createClient(token = accountWriter.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = writerClient.post(request = HttpRequest(url = URL.ResetPassword), body = accountWriter.user.uuid.toString()).status)
        assertEquals(expected = HttpStatusCode.OK, actual = writerClient.post(request = HttpRequest(url = URL.ResetPassword), body = FakeData.user.uuid.toString()).status)
    }

    /** Verifies that registering requires authentication. */
    @Test
    fun registerUnauthenticated() = runServerTest {
        installRouting()
        val client = createClient(token = null)

        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Register), body = FakeData.registrationForm).status)
    }

    /** Verifies that repeated failed logins for one username are refused with 429 Too Many Requests well before the global rate limit. */
    @Test
    fun loginThrottlesRepeatedFailures() = runServerTest {
        installRouting()
        val client = createClient(token = null)
        val credentials = UserCredentials(username = FakeData.adminCredentials.username, password = "wrong_password")

        val statuses = List(size = 30) { client.post(request = HttpRequest(url = URL.Login), body = credentials).status }

        assertTrue(actual = HttpStatusCode.TooManyRequests in statuses)
        assertEquals(expected = HttpStatusCode.TooManyRequests, actual = client.post(request = HttpRequest(url = URL.Login), body = FakeData.adminCredentials).status)
    }

    /** Verifies that logging in with a wrong password or an unknown username is rejected. */
    @Test
    fun loginWithInvalidCredentials() = runServerTest {
        installRouting()
        val client = createClient(token = null)

        assertEquals(
            expected = HttpStatusCode.Unauthorized,
            actual = client.post(request = HttpRequest(url = URL.Login), body = UserCredentials(username = FakeData.adminCredentials.username, password = "wrong_password")).status
        )
        assertEquals(
            expected = HttpStatusCode.Unauthorized,
            actual = client.post(request = HttpRequest(url = URL.Login), body = UserCredentials(username = "unknown", password = "pass123")).status
        )
    }

    /** Verifies that rejecting an unknown username takes at least half as long as rejecting a wrong password for a known one. */
    @Test
    fun loginTimingDoesNotRevealUsernames() = runServerTest {
        ServerConfigs.set { it.copy(maxLoginAttempts = 100) }
        installRouting()
        val client = createClient(token = null)
        val known = UserCredentials(username = FakeData.adminCredentials.username, password = "wrong_password")
        val unknown = UserCredentials(username = "unknown", password = "wrong_password")

        suspend fun HttpClient.medianLoginTime(credentials: UserCredentials): Duration {
            post(request = HttpRequest(url = URL.Login), body = credentials)
            return List(size = 5) { measureTime { post(request = HttpRequest(url = URL.Login), body = credentials) } }.sorted()[2]
        }

        val knownTime = client.medianLoginTime(credentials = known)
        val unknownTime = client.medianLoginTime(credentials = unknown)

        assertTrue(actual = unknownTime * 2 >= knownTime, message = "Unknown username: $unknownTime, wrong password: $knownTime")
    }

    /** Verifies that registering an account shows a notification of the created account to its owner. */
    @Test
    fun registerSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val form = FakeData.registrationForm(username = "notified_user", permissions = emptyMap())

        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Register), body = form).status)

        val notification = dependency.get().useCases.notificationsUseCases.getEntityNotifications(userUuid = form.user.uuid, entityType = EntityType.ACCOUNT).single()
        assertFalse(actual = notification.silent)
        assertEquals(expected = "notification_account_created", actual = notification.description)
    }

    /** Verifies that creating a tag takes the account edit permission, even for the own account, while a user removes its own tag without it, and that malformed and unauthenticated requests are refused. */
    @Test
    fun createAndRemoveTag() = runServerTest {
        installRouting()
        allowTags()
        val userClient = createClient(token = bearerToken.accessToken)
        val adminClient = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.Unauthorized, actual = createClient(token = null).post(request = HttpRequest(url = URL.CreateTag), body = FakeData.user.uuid.toString()).status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = adminClient.post(request = HttpRequest(url = URL.CreateTag), body = "not a uuid").status)
        // FakeData.account only reads accounts.
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = HttpRequest(url = URL.CreateTag), body = FakeData.user.uuid.toString()).status)

        val nfcWriter = seedUser(registrationForm = FakeData.registrationForm(username = "tag_nfc_writer", permissions = mapOf(PermissionType.NFC to PermissionType.NFC.full)))
        assertEquals(expected = HttpStatusCode.Forbidden, actual = createClient(token = nfcWriter.bearer.accessToken).post(request = HttpRequest(url = URL.CreateTag), body = nfcWriter.user.uuid.toString()).status)

        val tagWriter = seedUser(registrationForm = FakeData.registrationForm(username = "tag_writer", permissions = mapOf(PermissionType.ACCOUNT to PermissionType.ACCOUNT.full)))
        val writerClient = createClient(token = tagWriter.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.NotFound, actual = writerClient.post(request = HttpRequest(url = URL.CreateTag), body = uuid().toString()).status)
        val created = writerClient.post(request = HttpRequest(url = URL.CreateTag), body = FakeData.user.uuid.toString())
        assertEquals(expected = HttpStatusCode.OK, actual = created.status)
        assertEquals(expected = 32, actual = created.bodyAsText().length)
        assertEquals(expected = HttpStatusCode.OK, actual = writerClient.post(request = HttpRequest(url = URL.CreateTag), body = FakeData.adminUser.uuid.toString()).status)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = HttpRequest(url = URL.RemoveTag), body = FakeData.adminUser.uuid.toString()).status)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.post(request = HttpRequest(url = URL.RemoveTag), body = FakeData.user.uuid.toString()).status)
        assertEquals(expected = null, actual = userClient.ktorGet(urlString = "${URL.Accounts.path}/${FakeData.user.uuid}").body<Account>().tagCreatedAt)
        assertEquals(expected = HttpStatusCode.OK, actual = writerClient.post(request = HttpRequest(url = URL.RemoveTag), body = FakeData.adminUser.uuid.toString()).status)
    }

    /** Verifies that a tag logs in, that a set PIN is then asked for, with the attempts left after a wrong one, and that a removed tag no longer logs in. */
    @Test
    fun tagLoginAndPin() = runServerTest {
        installRouting()
        allowTags()
        val client = createClient(token = null)
        val userClient = createClient(token = bearerToken.accessToken)
        val secret = createClient(token = adminBearerToken.accessToken).post(request = HttpRequest(url = URL.CreateTag), body = FakeData.user.uuid.toString()).bodyAsText()
        val tagLogin = TagLogin(userUuid = FakeData.user.uuid, secret = secret)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = HttpRequest(url = URL.TagLogin), body = "No tag login").status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.TagLogin), body = tagLogin.copy(secret = "wrong_secret")).status)
        val login = client.post(request = HttpRequest(url = URL.TagLogin), body = tagLogin)
        assertEquals(expected = HttpStatusCode.OK, actual = login.status)
        val authentication = login.body<Authentication>()
        assertEquals(expected = FakeData.user.uuid, actual = authentication.user.uuid)

        val pinChange = PinChange(refreshToken = authentication.bearer.refreshToken, pin = "123456")
        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = HttpRequest(url = URL.Pin), body = "No PIN change").status)
        val invalidPin = client.post(request = HttpRequest(url = URL.Pin), body = pinChange.copy(pin = "12ab56"))
        assertEquals(expected = HttpStatusCode.BadRequest, actual = invalidPin.status)
        assertEquals(expected = PinFailure.Invalid, actual = invalidPin.body<PinFailure>())
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Pin), body = pinChange.copy(refreshToken = "invalid_refresh_token")).status)
        val set = client.post(request = HttpRequest(url = URL.Pin), body = pinChange)
        assertEquals(expected = HttpStatusCode.OK, actual = set.status)
        assertEquals(expected = FakeData.user.uuid, actual = set.body<Uuid>().unstamped())

        val required = client.post(request = HttpRequest(url = URL.TagLogin), body = tagLogin)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = required.status)
        assertEquals(expected = PinFailure.Required, actual = required.body<PinFailure>())
        val wrongPin = client.post(request = HttpRequest(url = URL.TagLogin), body = tagLogin.copy(pin = "000000"))
        assertEquals(expected = HttpStatusCode.BadRequest, actual = wrongPin.status)
        assertEquals(expected = PinFailure.WrongPin(remainingAttempts = ServerConfigs.value.maxPinAttempts - 1), actual = wrongPin.body<PinFailure>())
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.TagLogin), body = tagLogin.copy(pin = "123456")).status)

        assertEquals(expected = HttpStatusCode.OK, actual = userClient.post(request = HttpRequest(url = URL.RemoveTag), body = FakeData.user.uuid.toString()).status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.TagLogin), body = tagLogin.copy(pin = "123456")).status)
    }

    /** Verifies that wrong PINs lock the tag login with 429 Too Many Requests. */
    @Test
    fun tagLoginLocksAfterMaxPinAttempts() = runServerTest {
        ServerConfigs.set { it.copy(maxPinAttempts = 2) }
        installRouting()
        allowTags()
        val client = createClient(token = null)
        val secret = createClient(token = adminBearerToken.accessToken).post(request = HttpRequest(url = URL.CreateTag), body = FakeData.user.uuid.toString()).bodyAsText()
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Pin), body = PinChange(refreshToken = bearerToken.refreshToken, pin = "123456")).status)
        val tagLogin = TagLogin(userUuid = FakeData.user.uuid, secret = secret, pin = "000000")

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = HttpRequest(url = URL.TagLogin), body = tagLogin).status)
        assertEquals(expected = HttpStatusCode.TooManyRequests, actual = client.post(request = HttpRequest(url = URL.TagLogin), body = tagLogin).status)
        assertEquals(expected = HttpStatusCode.TooManyRequests, actual = client.post(request = HttpRequest(url = URL.TagLogin), body = tagLogin.copy(pin = "123456")).status)
    }

    /** Verifies that an account that can't log in with a password is answered 405 with the right password, that its password can't be reset, and that no tag is created for an account that can't log in with a tag. */
    @Test
    fun loginMethodsAreEnforced() = runServerTest {
        installRouting()
        val client = createClient(token = null)
        val adminClient = createClient(token = adminBearerToken.accessToken)

        val passwordOnly = FakeData.account.copy(loginMethods = setOf(LoginMethod.PASSWORD), modifiedAt = now())
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = passwordOnly).status)
        assertEquals(expected = HttpStatusCode.Conflict, actual = adminClient.post(request = HttpRequest(url = URL.CreateTag), body = FakeData.user.uuid.toString()).status)

        val tagOnly = FakeData.account.copy(loginMethods = setOf(LoginMethod.TAG), modifiedAt = now())
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = tagOnly).status)
        assertEquals(expected = HttpStatusCode.MethodNotAllowed, actual = client.post(request = HttpRequest(url = URL.Login), body = FakeData.credentials).status)
        assertEquals(expected = HttpStatusCode.Conflict, actual = adminClient.post(request = HttpRequest(url = URL.ResetPassword), body = FakeData.user.uuid.toString()).status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = tagOnly.copy(loginMethods = emptySet())).status)
    }

    /** Verifies that a user with the account edit permission resets the PIN of another user's account with a tag, receiving a temporary PIN that logs in, and that it is refused on the own account, without the permission, without a tag and for malformed requests. */
    @Test
    fun resetPin() = runServerTest {
        installRouting()
        allowTags()
        val client = createClient(token = null)
        val adminClient = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.ResetPin), body = FakeData.user.uuid.toString()).status)
        // FakeData.account only reads accounts.
        assertEquals(expected = HttpStatusCode.Forbidden, actual = createClient(token = bearerToken.accessToken).post(request = HttpRequest(url = URL.ResetPin), body = FakeData.adminUser.uuid.toString()).status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = adminClient.post(request = HttpRequest(url = URL.ResetPin), body = "not a uuid").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = adminClient.post(request = HttpRequest(url = URL.ResetPin), body = FakeData.adminUser.uuid.toString()).status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = adminClient.post(request = HttpRequest(url = URL.ResetPin), body = uuid().toString()).status)
        assertEquals(expected = HttpStatusCode.Conflict, actual = adminClient.post(request = HttpRequest(url = URL.ResetPin), body = FakeData.user.uuid.toString()).status)

        val secret = adminClient.post(request = HttpRequest(url = URL.CreateTag), body = FakeData.user.uuid.toString()).bodyAsText()
        val reset = adminClient.post(request = HttpRequest(url = URL.ResetPin), body = FakeData.user.uuid.toString())
        assertEquals(expected = HttpStatusCode.OK, actual = reset.status)
        val temporaryPin = reset.bodyAsText()
        assertEquals(expected = TagLogin.PIN_LENGTH, actual = temporaryPin.length)

        val tagLogin = TagLogin(userUuid = FakeData.user.uuid, secret = secret)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = HttpRequest(url = URL.TagLogin), body = tagLogin).status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.TagLogin), body = tagLogin.copy(pin = temporaryPin)).status)
    }
}
