package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import io.ktor.client.call.body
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
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.Permissions
import com.app.builder.domain.user.User
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet

class UserTest: TestCase() {

    /** The permissions of a user that edits its own user only. */
    private val selfEditorPermissions: Permissions = mapOf(PermissionType.USER to mapOf(PermissionAction.EDIT to PermissionScope.MINE))

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(users = true, accounts = true) }
    }

    /** Verifies that fetching users requires authentication and supports pagination. */
    @Test
    fun getUsers() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.Users)).status)

        val adminClient = createClient(token = bearerToken.accessToken)
        val request = HttpRequest(url = URL.Users, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val response = adminClient.get(request = request)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        val allUsers = response.body<List<User>>()
        assertEquals(expected = setOf(FakeData.adminUser, FakeData.user), actual = allUsers.unstamped().toSet())

        val firstPageRequest = HttpRequest(url = URL.Users, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z", Query.PageSize to "1"))
        val firstPageResponse = adminClient.get(request = firstPageRequest).body<List<User>>()
        assertEquals(expected = listOf(allUsers.first()), actual = firstPageResponse)

        val secondPageRequest = HttpRequest(
            url = URL.Users,
            queryMap = mapOf(
                Query.LastSyncUtc to "1970-01-01T00:00:00Z",
                Query.PageSize to "1",
                Query.CursorUtc to firstPageResponse.last().receivedAt.toString(),
                Query.CursorUuid to firstPageResponse.last().uuid.toString()
            )
        )
        assertEquals(expected = listOf(allUsers.last()), actual = adminClient.get(request = secondPageRequest).body<List<User>>())
    }

    /** Verifies that upserting a user requires authentication, enforces ownership, and rejects invalid bodies. */
    @Test
    fun upsertUser() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Users), body = FakeData.adminUser).status)

        val selfEditorAuth = seedUser(registrationForm = FakeData.registrationForm(username = "self_editor", permissions = selfEditorPermissions))
        val authenticatedClient = createClient(token = selfEditorAuth.bearer.accessToken)
        val response = authenticatedClient.post(request = HttpRequest(url = URL.Users), body = FakeData.user.copy(uuid = uuid()))
        assertEquals(expected = HttpStatusCode.Forbidden, actual = response.status)

        val newUser = selfEditorAuth.user.copy(name = "Renamed User")
        val userResponse = authenticatedClient.post(request = HttpRequest(url = URL.Users), body = newUser)
        assertEquals(expected = HttpStatusCode.OK, actual = userResponse.status)
        assertEquals(expected = newUser, actual = userResponse.body<User>().unstamped())

        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = adminClient.post(request = HttpRequest(url = URL.Users), body = "not a user").status)

        val newAdmin = FakeData.adminUser.copy(name = "Renamed Admin")
        val adminResponse = adminClient.post(request = HttpRequest(url = URL.Users), body = newAdmin)
        assertEquals(expected = HttpStatusCode.OK, actual = adminResponse.status)
        assertEquals(expected = newAdmin, actual = adminResponse.body<User>().unstamped())
    }

    /** Verifies fetching a single user by UUID: returns the user, 404s when missing, and 400s on a malformed UUID. */
    @Test
    fun getUser() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.ktorGet(urlString = "${URL.Users.path}/not-a-uuid").status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.ktorGet(urlString = "${URL.Users.path}/${uuid()}").status)

        val response = client.ktorGet(urlString = "${URL.Users.path}/${FakeData.adminUser.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = FakeData.adminUser, actual = response.body<User>().unstamped())
    }

    /** Verifies that a user granted the edition of every user can update another user's record. */
    @Test
    fun upsertUserPrivilegedCrossUserUpdate() = runServerTest {
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)

        val updatedUser = FakeData.user.copy(name = "Updated By Admin", avatar = "avatar")

        val response = adminClient.post(request = HttpRequest(url = URL.Users), body = updatedUser)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = updatedUser, actual = response.body<User>().unstamped())

        val fetched = adminClient.ktorGet(urlString = "${URL.Users.path}/${updatedUser.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = fetched.status)
        assertEquals(expected = updatedUser, actual = fetched.body<User>().unstamped())
    }

    /** Verifies that a user granted the edition of its own user whose account is disabled can still apply an edit to itself that predates the disabling, which leaves its user deleted, and that a later edit is refused. */
    @Test
    fun upsertUserDrainsEditsThatPredateTheDisabling() = runServerTest {
        installRouting()

        val selfEditor = FakeData.registrationForm(username = "self_editor", permissions = selfEditorPermissions)
        val selfEditorAuth = seedUser(registrationForm = selfEditor)
        val deletedAt = now()
        val deletedUser = selfEditor.user.copy(deletedAt = deletedAt)
        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = selfEditor.account.copy(deletedAt = deletedAt)).status)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Users), body = deletedUser).status)

        val deletedUserClient = createClient(token = selfEditorAuth.bearer.accessToken)
        val response = deletedUserClient.post(
            request = HttpRequest(url = URL.Users, headerMap = mapOf(Header.RequestUtc to (deletedAt - 60_000L.milliseconds).toString())),
            body = selfEditor.user.copy(name = "Resurrected", deletedAt = null)
        )
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)

        val later = deletedUserClient.post(
            request = HttpRequest(url = URL.Users, headerMap = mapOf(Header.RequestUtc to (deletedAt + 60_000L.milliseconds).toString())),
            body = selfEditor.user.copy(name = "Later", deletedAt = null)
        )
        assertEquals(expected = HttpStatusCode.Forbidden, actual = later.status)

        val fetched = adminClient.ktorGet(urlString = "${URL.Users.path}/${selfEditor.user.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = fetched.status)
        val stored = fetched.body<User>()
        assertEquals(expected = "Resurrected", actual = stored.name)
        assertEquals(expected = deletedAt.toEpochMilliseconds(), actual = stored.deletedAt?.toEpochMilliseconds())
    }

    /** Verifies that fetching a single user requires authentication, that a user without the user read permission lists and gets only itself, and that a user changes itself only when granted the edition of its own user and others only when granted the edition of every user. */
    @Test
    fun userRoutesRequireAuthenticationAndPermission() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.ktorGet(urlString = "${URL.Users.path}/${FakeData.user.uuid}").status)

        val noUserPermissionAuth = seedUser(registrationForm = FakeData.registrationForm(username = "no_user_permission", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly)))
        val noUserPermissionClient = createClient(token = noUserPermissionAuth.bearer.accessToken)
        assertEquals(expected = listOf(noUserPermissionAuth.user.uuid), actual = noUserPermissionClient.get(request = HttpRequest(url = URL.Users)).body<List<User>>().map { it.uuid })
        assertEquals(expected = HttpStatusCode.OK, actual = noUserPermissionClient.ktorGet(urlString = "${URL.Users.path}/${noUserPermissionAuth.user.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = noUserPermissionClient.ktorGet(urlString = "${URL.Users.path}/${FakeData.user.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = noUserPermissionClient.post(request = HttpRequest(url = URL.Users), body = noUserPermissionAuth.user.copy(name = "Renamed")).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = noUserPermissionClient.post(request = HttpRequest(url = URL.Users), body = FakeData.user.copy(name = "Renamed")).status)

        val readOnlyAuth = seedUser(registrationForm = FakeData.registrationForm(username = "read_only_user", permissions = mapOf(PermissionType.USER to PermissionType.USER.readOnly)))
        val readOnlyClient = createClient(token = readOnlyAuth.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = readOnlyClient.get(request = HttpRequest(url = URL.Users)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = readOnlyClient.post(request = HttpRequest(url = URL.Users), body = readOnlyAuth.user.copy(name = "Renamed")).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = readOnlyClient.post(request = HttpRequest(url = URL.Users), body = FakeData.user.copy(name = "Renamed")).status)

        val selfEditorAuth = seedUser(registrationForm = FakeData.registrationForm(username = "self_editor", permissions = selfEditorPermissions))
        val selfEditorClient = createClient(token = selfEditorAuth.bearer.accessToken)
        assertEquals(expected = listOf(selfEditorAuth.user.uuid), actual = selfEditorClient.get(request = HttpRequest(url = URL.Users)).body<List<User>>().map { it.uuid })
        assertEquals(expected = HttpStatusCode.OK, actual = selfEditorClient.post(request = HttpRequest(url = URL.Users), body = selfEditorAuth.user.copy(name = "Renamed")).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = selfEditorClient.post(request = HttpRequest(url = URL.Users), body = FakeData.user.copy(name = "Renamed")).status)

        val editorAuth = seedUser(registrationForm = FakeData.registrationForm(username = "user_editor", permissions = mapOf(PermissionType.USER to mapOf(PermissionAction.EDIT to PermissionScope.ALL))))
        val editorClient = createClient(token = editorAuth.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = editorClient.post(request = HttpRequest(url = URL.Users), body = FakeData.user.copy(name = "Renamed")).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = editorClient.post(request = HttpRequest(url = URL.Users), body = FakeData.user.copy(uuid = uuid())).status)
    }

    /** Verifies that a user granted only the edition of its own user is refused deleting itself, and stays stored as it was. */
    @Test
    fun upsertUserCannotDeleteItself() = runServerTest {
        installRouting()

        val selfEditorAuth = seedUser(registrationForm = FakeData.registrationForm(username = "self_editor", permissions = selfEditorPermissions))
        val client = createClient(token = selfEditorAuth.bearer.accessToken)
        val response = client.post(request = HttpRequest(url = URL.Users), body = selfEditorAuth.user.copy(name = "Deleted", deletedAt = now()))
        assertEquals(expected = HttpStatusCode.Forbidden, actual = response.status)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = selfEditorAuth.user.unstamped(), actual = adminClient.ktorGet(urlString = "${URL.Users.path}/${selfEditorAuth.user.uuid}").body<User>().unstamped())
    }

    /** Verifies that deleting a user is rejected while its account is active, and accepted once the account is disabled or when the user has no account. */
    @Test
    fun deleteUserRequiresDisabledAccount() = runServerTest {
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val deletedUser = FakeData.user.copy(deletedAt = now())

        assertEquals(expected = HttpStatusCode.Conflict, actual = adminClient.post(request = HttpRequest(url = URL.Users), body = deletedUser).status)
        assertNull(actual = adminClient.ktorGet(urlString = "${URL.Users.path}/${FakeData.user.uuid}").body<User>().deletedAt)

        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Accounts), body = FakeData.account.copy(deletedAt = now())).status)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Users), body = deletedUser).status)
        assertNotNull(actual = adminClient.ktorGet(urlString = "${URL.Users.path}/${FakeData.user.uuid}").body<User>().deletedAt)

        val userWithoutAccount = FakeData.user.copy(uuid = uuid(), name = "No Account")
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Users), body = userWithoutAccount).status)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Users), body = userWithoutAccount.copy(deletedAt = now())).status)
    }

    /** Verifies that fetching users with a watermark older than the tombstone retention is refused with 410, so the client runs a full sync. */
    @Test
    fun getUsersWithExpiredWatermarkIsGone() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes

        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.Users, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }
}
