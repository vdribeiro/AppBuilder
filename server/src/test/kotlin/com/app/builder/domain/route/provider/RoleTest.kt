package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import io.ktor.client.call.body
import io.ktor.http.HttpStatusCode
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.data.http.Header
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.post
import com.app.builder.domain.EntityType
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.role.Role
import com.app.builder.domain.usecase.notification.getEntityNotifications
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet

class RoleTest: TestCase() {

    /** A role granting the reading of tasks. */
    private val role = Role(name = "Task Reader", description = "Reads tasks", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly))

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(accounts = true) }
    }

    /** Verifies that fetching roles requires authentication, and returns the posted roles to a user without any permission. */
    @Test
    fun getRoles() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.Roles)).status)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        val rolesRequest = HttpRequest(url = URL.Roles, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val emptyResponse = adminClient.get(request = rolesRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = emptyResponse.status)
        assertTrue(actual = emptyResponse.body<List<Role>>().isEmpty())

        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Roles), body = role).status)
        assertEquals(expected = listOf(element = role), actual = adminClient.get(request = rolesRequest).body<List<Role>>().unstamped())

        val noPermissionAuth = seedUser(registrationForm = FakeData.registrationForm(username = "no_permission_user", permissions = emptyMap()))
        val noPermissionClient = createClient(token = noPermissionAuth.bearer.accessToken)
        val listResponse = noPermissionClient.get(request = rolesRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = listResponse.status)
        assertEquals(expected = listOf(element = role), actual = listResponse.body<List<Role>>().unstamped())
    }

    /** Verifies fetching a single role by UUID: requires authentication, returns the role to a user without any permission, 404s when missing, and 400s on a malformed UUID. */
    @Test
    fun getRole() = runServerTest {
        installRouting()
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = createClient(token = null).ktorGet(urlString = "${URL.Roles.path}/${role.uuid}").status)

        val noPermissionAuth = seedUser(registrationForm = FakeData.registrationForm(username = "no_permission_user", permissions = emptyMap()))
        val client = createClient(token = noPermissionAuth.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.ktorGet(urlString = "${URL.Roles.path}/not-a-uuid").status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.ktorGet(urlString = "${URL.Roles.path}/${uuid()}").status)

        assertEquals(expected = HttpStatusCode.OK, actual = createClient(token = adminBearerToken.accessToken).post(request = HttpRequest(url = URL.Roles), body = role).status)
        val response = client.ktorGet(urlString = "${URL.Roles.path}/${role.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = role, actual = response.body<Role>().unstamped())
    }

    /** Verifies that upserting a role requires authentication, the account edit permission and a valid body, and returns the saved role. */
    @Test
    fun upsertRole() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.Roles)

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = request, body = role).status)

        // FakeData.account only reads accounts.
        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = request, body = role).status)

        val otherActions = PermissionType.ACCOUNT.full - PermissionAction.EDIT
        val otherActionsAuth = seedUser(registrationForm = FakeData.registrationForm(username = "account_without_edit", permissions = mapOf(PermissionType.ACCOUNT to otherActions)))
        assertEquals(expected = HttpStatusCode.Forbidden, actual = createClient(token = otherActionsAuth.bearer.accessToken).post(request = request, body = role).status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = userClient.ktorGet(urlString = "${URL.Roles.path}/${role.uuid}").status)

        val editorAuth = seedUser(registrationForm = FakeData.registrationForm(username = "account_editor", permissions = mapOf(PermissionType.ACCOUNT to mapOf(PermissionAction.EDIT to PermissionScope.ALL))))
        val editorClient = createClient(token = editorAuth.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = editorClient.post(request = request, body = "invalid body").status)

        val response = editorClient.post(request = request, body = role)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = role, actual = response.body<Role>().unstamped())

        val edited = role.copy(name = "Edited", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.full))
        assertEquals(expected = HttpStatusCode.OK, actual = editorClient.post(request = request, body = edited).status)
        assertEquals(expected = edited, actual = userClient.ktorGet(urlString = "${URL.Roles.path}/${role.uuid}").body<Role>().unstamped())
    }

    /** Verifies that a user without the account edit permission can send a stored role again unchanged, but can't change it. */
    @Test
    fun upsertUnchangedRole() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.Roles)
        assertEquals(expected = HttpStatusCode.OK, actual = createClient(token = adminBearerToken.accessToken).post(request = request, body = role).status)

        // FakeData.account only reads accounts.
        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.post(request = request, body = role).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = request, body = role.copy(description = "Edited")).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = request, body = role.copy(permissions = emptyMap())).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = request, body = role.copy(deletedAt = now())).status)

        assertEquals(expected = role, actual = userClient.ktorGet(urlString = "${URL.Roles.path}/${role.uuid}").body<Role>().unstamped())
    }

    /** Verifies that upserting a role with an action its permission type does not have, or in a scope the action cannot be granted in, answers 400 and stores no role. */
    @Test
    fun upsertRoleRejectsPermissionsThatCannotBeGranted() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        listOf(
            PermissionType.PUSH to mapOf(PermissionAction.READ to PermissionScope.ALL),
            PermissionType.MATERIAL to mapOf(PermissionAction.READ to PermissionScope.MINE),
            PermissionType.DEVICE_LOCATION to mapOf(PermissionAction.CREATE to PermissionScope.ALL),
            PermissionType.TASK to emptyMap()
        ).forEach {
            assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = HttpRequest(url = URL.Roles), body = role.copy(permissions = role.permissions + it)).status, message = "$it")
        }

        assertEquals(expected = HttpStatusCode.NotFound, actual = client.ktorGet(urlString = "${URL.Roles.path}/${role.uuid}").status)
    }

    /** Verifies that upserting a role with its deletedAt set stores it as deleted, and that it is still listed. */
    @Test
    fun deleteRole() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val request = HttpRequest(url = URL.Roles)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = role).status)

        val deleted = role.copy(modifiedAt = now() + 1.seconds, deletedAt = now() + 1.seconds)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = deleted).status)

        assertNotNull(actual = client.ktorGet(urlString = "${URL.Roles.path}/${role.uuid}").body<Role>().deletedAt)
        assertEquals(expected = listOf(element = deleted), actual = client.get(request = request).body<List<Role>>().unstamped())
    }

    /** Verifies that fetching roles paginates using the receivedAt/UUID cursor. */
    @Test
    fun getRolesPaginated() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        val first = role.copy(uuid = uuid(), modifiedAt = now())
        val second = role.copy(uuid = uuid(), modifiedAt = now() + 1.seconds)
        client.post(request = HttpRequest(url = URL.Roles), body = first)
        client.post(request = HttpRequest(url = URL.Roles), body = second)

        val firstPageRequest = HttpRequest(url = URL.Roles, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z", Query.PageSize to "1"))
        val firstPageResponse = client.get(request = firstPageRequest).body<List<Role>>()
        assertEquals(expected = 1, actual = firstPageResponse.size)

        val secondPageRequest = HttpRequest(
            url = URL.Roles,
            queryMap = mapOf(
                Query.LastSyncUtc to "1970-01-01T00:00:00Z",
                Query.PageSize to "1",
                Query.CursorUtc to firstPageResponse.last().receivedAt.toString(),
                Query.CursorUuid to firstPageResponse.last().uuid.toString()
            )
        )
        val secondPageResponse = client.get(request = secondPageRequest).body<List<Role>>()
        assertEquals(expected = 1, actual = secondPageResponse.size)
        assertEquals(expected = setOf(first, second), actual = (firstPageResponse + secondPageResponse).unstamped().toSet())
    }

    /** Verifies that the role routes answer 404 while the accounts flag is off. */
    @Test
    fun roleRoutesFollowTheAccountsFlag() = runServerTest {
        ServerFlags.set { it.copy(accounts = false) }
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.NotFound, actual = client.get(request = HttpRequest(url = URL.Roles)).status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.post(request = HttpRequest(url = URL.Roles), body = role).status)
    }

    /** Verifies that a database failure while listing roles answers 500. */
    @Test
    fun getRolesDatabaseFailure() = runServerTest {
        installRouting()
        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        database.get().reset()

        assertEquals(expected = HttpStatusCode.InternalServerError, actual = authenticatedClient.get(request = HttpRequest(url = URL.Roles)).status)
    }

    /** Verifies that fetching roles with a watermark older than the tombstone retention is refused with 410. */
    @Test
    fun getRolesWithExpiredWatermarkIsGone() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes

        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.Roles, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }

    /** Verifies that upserting a role saves a silent notification for the users that read every account, carrying the device that made the change. */
    @Test
    fun upsertRoleSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val deviceUuid = uuid()

        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Roles, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString())), body = role).status)

        val notification = dependency.get().useCases.notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.ROLE).single()
        assertTrue(actual = notification.silent)
        assertEquals(expected = deviceUuid, actual = notification.authorDeviceUuid)
    }
}
