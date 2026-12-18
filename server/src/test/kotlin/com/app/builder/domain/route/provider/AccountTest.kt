package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import io.ktor.client.call.body
import io.ktor.client.request.header
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpStatusCode
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.http.Header
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.post
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.account.TagLoginTier
import com.app.builder.domain.devicetoken.DeviceToken
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.usecase.notification.getEntityNotifications
import com.app.builder.domain.usecase.registry.getAllRegistries
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet

class AccountTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(users = true, accounts = true) }
    }

    /** Verifies fetching a single account by user UUID: requires authentication, returns the account without its password hash, 404s when missing, and 400s on a malformed UUID. */
    @Test
    fun getAccount() = runServerTest {
        installRouting()
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = createClient(token = null).ktorGet(urlString = "${URL.Accounts.path}/${FakeData.adminUser.uuid}").status)

        // FakeData.account only reads accounts.
        val client = createClient(token = bearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.ktorGet(urlString = "${URL.Accounts.path}/not-a-uuid").status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.ktorGet(urlString = "${URL.Accounts.path}/${uuid()}").status)

        val response = client.ktorGet(urlString = "${URL.Accounts.path}/${FakeData.adminUser.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertFalse(actual = response.bodyAsText().contains(other = "hash", ignoreCase = true))
        assertEquals(expected = FakeData.adminAccount, actual = response.body<Account>().unstamped())
    }

    /** Verifies that fetching accounts requires authentication, gives a user without the account read permission only its own account, returns the accounts without their password hashes, and supports pagination. */
    @Test
    fun getAccounts() = runServerTest {
        installRouting()
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = createClient(token = null).get(request = HttpRequest(url = URL.Accounts)).status)

        val noAccountAuth = seedUser(registrationForm = FakeData.registrationForm(username = "no_account_permission", permissions = mapOf(PermissionType.USER to PermissionType.USER.full)))
        assertEquals(expected = listOf(noAccountAuth.user.uuid), actual = createClient(token = noAccountAuth.bearer.accessToken).get(request = HttpRequest(url = URL.Accounts)).body<List<Account>>().map { it.userUuid })

        // FakeData.account only reads accounts.
        val client = createClient(token = bearerToken.accessToken)
        val response = client.get(request = HttpRequest(url = URL.Accounts, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z")))
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertFalse(actual = response.bodyAsText().contains(other = "hash", ignoreCase = true))
        val allAccounts = response.body<List<Account>>()
        assertEquals(expected = 3, actual = allAccounts.size)
        assertTrue(actual = allAccounts.unstamped().containsAll(elements = listOf(FakeData.adminAccount, FakeData.account)))

        val firstPage = client.get(request = HttpRequest(url = URL.Accounts, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z", Query.PageSize to "1"))).body<List<Account>>()
        assertEquals(expected = listOf(allAccounts.first()), actual = firstPage)

        val secondPageRequest = HttpRequest(
            url = URL.Accounts,
            queryMap = mapOf(
                Query.LastSyncUtc to "1970-01-01T00:00:00Z",
                Query.PageSize to "1",
                Query.CursorUtc to firstPage.last().receivedAt.toString(),
                Query.CursorUuid to firstPage.last().userUuid.toString()
            )
        )
        assertEquals(expected = listOf(allAccounts[1]), actual = client.get(request = secondPageRequest).body<List<Account>>())
    }

    /** Verifies that fetching accounts with a watermark older than the tombstone retention is refused with 410, so the client runs a full sync. */
    @Test
    fun getAccountsWithExpiredWatermarkIsGone() = runServerTest {
        installRouting()
        val client = createClient(token = bearerToken.accessToken)
        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes

        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.Accounts, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }

    /** Verifies that a user without any account permission can read its own account but not another user's. */
    @Test
    fun getAccountRequiresReadPermission() = runServerTest {
        installRouting()

        val noAccountAuth = seedUser(registrationForm = FakeData.registrationForm(username = "no_account_permission", permissions = mapOf(PermissionType.USER to PermissionType.USER.full)))
        val client = createClient(token = noAccountAuth.bearer.accessToken)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.Accounts.path}/${FakeData.user.uuid}").status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.ktorGet(urlString = "${URL.Accounts.path}/${noAccountAuth.user.uuid}").status)
    }

    /** Verifies that reading the account of another user is recorded in the registry, while reading the caller's own account is not. */
    @Test
    fun getAccountRecordsOnlyOtherUsers() = runServerTest {
        installRouting()
        val client = createClient(token = bearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.OK, actual = client.ktorGet(urlString = "${URL.Accounts.path}/${FakeData.user.uuid}") { registryHeaders().forEach { header(key = it.key.header, value = it.value) } }.status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.ktorGet(urlString = "${URL.Accounts.path}/${FakeData.adminUser.uuid}") { registryHeaders().forEach { header(key = it.key.header, value = it.value) } }.status)

        awaitUntil { dependency.get().useCases.registryUseCases.getAllRegistries().isNotEmpty() }
        val registry = dependency.get().useCases.registryUseCases.getAllRegistries().single()
        assertEquals(expected = "GET", actual = registry.requestType)
        assertEquals(expected = EntityType.ACCOUNT, actual = registry.entityType)
        assertEquals(expected = FakeData.adminUser.uuid, actual = registry.entityUuid)
        assertEquals(expected = FakeData.user.uuid, actual = registry.userUuid)
    }

    /** Verifies that upserting an account requires authentication and the account edit permission, 404s for a user without an account, 409s for a taken username, rejects invalid bodies, and stores the change. */
    @Test
    fun upsertAccount() = runServerTest {
        installRouting()
        val updated = FakeData.account.copy(username = "renamed", permissions = FakeData.account.permissions + (PermissionType.TASK to PermissionType.TASK.full), loginMethods = setOf(LoginMethod.TAG), minTagLoginTier = TagLoginTier.PIN)

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Accounts), body = updated).status)

        // FakeData.account only reads accounts, so it cannot change any account, not even its own.
        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = HttpRequest(url = URL.Accounts), body = updated).status)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = "not an account").status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = updated.copy(userUuid = uuid())).status)
        assertEquals(expected = HttpStatusCode.Conflict, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = updated.copy(username = FakeData.adminAccount.username)).status)

        val response = adminClient.post(request = HttpRequest(url = URL.Accounts), body = updated)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = updated, actual = response.body<Account>().unstamped())
        assertEquals(expected = updated, actual = adminClient.ktorGet(urlString = "${URL.Accounts.path}/${FakeData.user.uuid}").body<Account>().unstamped())
    }

    /** Verifies that upserting an account with an action its permission type does not have, or in a scope the action cannot be granted in, answers 400 and keeps the stored account. */
    @Test
    fun upsertAccountRejectsPermissionsThatCannotBeGranted() = runServerTest {
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)

        listOf(
            PermissionType.PUSH to mapOf(PermissionAction.READ to PermissionScope.ALL),
            PermissionType.MATERIAL to mapOf(PermissionAction.READ to PermissionScope.MINE),
            PermissionType.DEVICE_LOCATION to mapOf(PermissionAction.CREATE to PermissionScope.ALL),
            PermissionType.TASK to emptyMap()
        ).forEach {
            val account = FakeData.account.copy(permissions = FakeData.account.permissions + it)
            assertEquals(expected = HttpStatusCode.BadRequest, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = account).status, message = "$it")
        }

        assertEquals(expected = FakeData.account, actual = adminClient.ktorGet(urlString = "${URL.Accounts.path}/${FakeData.user.uuid}").body<Account>().unstamped())
    }

    /** Verifies that an account is changed and disabled only by a user granted the matching action on accounts. */
    @Test
    fun upsertAccountRequiresTheActionOfTheWrite() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.Accounts)

        val editor = seedUser(registrationForm = FakeData.registrationForm(username = "account_editor", permissions = mapOf(PermissionType.ACCOUNT to mapOf(PermissionAction.EDIT to PermissionScope.ALL))))
        val editorClient = createClient(token = editor.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = editorClient.post(request = request, body = FakeData.account.copy(deletedAt = now())).status)
        assertEquals(expected = HttpStatusCode.OK, actual = editorClient.post(request = request, body = FakeData.account.copy(username = "edited")).status)

        val deleter = seedUser(registrationForm = FakeData.registrationForm(username = "account_deleter", permissions = mapOf(PermissionType.ACCOUNT to mapOf(PermissionAction.DELETE to PermissionScope.ALL))))
        val deleterClient = createClient(token = deleter.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = deleterClient.post(request = request, body = FakeData.account.copy(username = "edited_again")).status)
        assertEquals(expected = HttpStatusCode.OK, actual = deleterClient.post(request = request, body = FakeData.account.copy(username = "edited", deletedAt = now())).status)
    }

    /** Verifies that a user can rename its own account, but is refused changing its own permissions, login methods or minimum tag login tier, or disabling its own account, which stays as stored. */
    @Test
    fun upsertOwnAccount() = runServerTest {
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val renamed = FakeData.adminAccount.copy(username = "renamed_admin")

        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = renamed).status)
        assertEquals(
            expected = HttpStatusCode.Forbidden,
            actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = renamed.copy(permissions = renamed.permissions - PermissionType.ACCOUNT)).status
        )
        assertEquals(expected = HttpStatusCode.Forbidden, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = renamed.copy(deletedAt = now())).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = renamed.copy(minTagLoginTier = TagLoginTier.PIN)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = renamed.copy(loginMethods = setOf(LoginMethod.PASSWORD))).status)

        assertEquals(expected = renamed, actual = adminClient.ktorGet(urlString = "${URL.Accounts.path}/${FakeData.adminUser.uuid}").body<Account>().unstamped())
    }

    /** Verifies that a permission change applies to the account's existing session before its access token expires. */
    @Test
    fun upsertAccountAppliesPermissionsImmediately() = runServerTest {
        installRouting()

        val userClient = createClient(token = bearerToken.accessToken)
        val adminUserUrl = "${URL.Users.path}/${FakeData.adminUser.uuid}"
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.ktorGet(urlString = adminUserUrl).status)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        val revoked = FakeData.account.copy(permissions = FakeData.account.permissions - PermissionType.USER)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = revoked).status)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.ktorGet(urlString = adminUserUrl).status)
    }

    /** Verifies that a disabled account still reads its own account, alone and in the list whichever its permissions, and no other account. */
    @Test
    fun disabledAccountReadsOnlyItself() = runServerTest {
        installRouting()
        // FakeData.account only reads accounts.
        val userClient = createClient(token = bearerToken.accessToken)
        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = FakeData.account.copy(deletedAt = now())).status)

        val response = userClient.ktorGet(urlString = "${URL.Accounts.path}/${FakeData.user.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertNotNull(actual = response.body<Account>().deletedAt)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.ktorGet(urlString = "${URL.Accounts.path}/${FakeData.adminUser.uuid}").status)
        assertEquals(expected = listOf(FakeData.user.uuid), actual = userClient.get(request = HttpRequest(url = URL.Accounts)).body<List<Account>>().map { it.userUuid })
    }

    /** Verifies that disabling an account purges its user's device tokens and refuses its session further reads. */
    @Test
    fun disablingAccountPurgesDeviceTokens() = runServerTest {
        ServerFlags.set { it.copy(pushFirebase = true) }
        installRouting()
        val deviceTokenUseCases = dependency.get().useCases.deviceTokenUseCases

        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.post<DeviceToken>(request = HttpRequest(url = URL.DeviceTokens), body = DeviceToken(deviceUuid = uuid(), token = "fcmToken")).status)
        assertEquals(expected = 1, actual = deviceTokenUseCases.getTokens(userUuid = FakeData.user.uuid).successData().size)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = FakeData.account.copy(deletedAt = now())).status)

        assertTrue(actual = deviceTokenUseCases.getTokens(userUuid = FakeData.user.uuid).successData().isEmpty())
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.get(request = HttpRequest(url = URL.Users)).status)
    }

    /** Verifies that updating the account of another user shows a notification to its owner, and saves a silent one for the author, carrying the device that made the change. */
    @Test
    fun upsertAccountSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val deviceUuid = uuid()
        val notificationsUseCases = dependency.get().useCases.notificationsUseCases

        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Accounts, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString())), body = FakeData.account.copy(permissions = emptyMap())).status)

        val owner = notificationsUseCases.getEntityNotifications(userUuid = FakeData.user.uuid, entityType = EntityType.ACCOUNT).single()
        assertFalse(actual = owner.silent)
        assertNull(actual = owner.authorDeviceUuid)
        val author = notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.ACCOUNT).single()
        assertTrue(actual = author.silent)
        assertEquals(expected = deviceUuid, actual = author.authorDeviceUuid)
    }
}
