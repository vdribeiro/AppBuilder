package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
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
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.task.Task
import com.app.builder.domain.usecase.notification.getEntityNotifications
import com.app.builder.domain.usecase.registry.getAllRegistries
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet

class TaskTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(tasks = true) }
    }

    /** Verifies that fetching tasks requires authentication and reflects previously posted tasks. */
    @Test
    fun getTasks() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.Tasks)).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val tasksRequest = HttpRequest(url = URL.Tasks, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val emptyResponse = authenticatedClient.get(request = tasksRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = emptyResponse.status)
        assertTrue(actual = emptyResponse.body<List<Task>>().isEmpty())

        authenticatedClient.post(request = HttpRequest(url = URL.Tasks), body = FakeData.task)
        val listResponse = authenticatedClient.get(request = tasksRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = listResponse.status)
        assertEquals(expected = 1, actual = listResponse.body<List<Task>>().size)
    }

    /** Verifies that upserting a task requires authentication and a valid body, and returns the saved task. */
    @Test
    fun upsertTask() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Tasks), body = FakeData.task).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val authenticatedRequest = HttpRequest(url = URL.Tasks)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = authenticatedClient.post(request = authenticatedRequest, body = "invalid body").status)

        val response = authenticatedClient.post(request = authenticatedRequest, body = FakeData.task)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = FakeData.task, actual = response.body<Task>().unstamped())
    }

    /** Verifies that a task write sent without the registry headers is never stored without a registry entry. */
    @Test
    fun upsertTaskWithoutRegistryHeadersIsAudited() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken, registryHeaders = false)

        client.post(request = HttpRequest(url = URL.Tasks), body = FakeData.task)

        val stored = client.ktorGet(urlString = "${URL.Tasks.path}/${FakeData.task.uuid}").status == HttpStatusCode.OK
        val audited = dependency.get().useCases.registryUseCases.getAllRegistries().any { it.entityUuid == FakeData.task.uuid }
        assertEquals(expected = stored, actual = audited)
    }

    /** Verifies fetching a single task by UUID: returns the task, 404s when missing, and 400s on a malformed UUID. */
    @Test
    fun getTask() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.ktorGet(urlString = "${URL.Tasks.path}/not-a-uuid").status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.ktorGet(urlString = "${URL.Tasks.path}/${uuid()}").status)

        client.post(request = HttpRequest(url = URL.Tasks), body = FakeData.task)
        val response = client.ktorGet(urlString = "${URL.Tasks.path}/${FakeData.task.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = FakeData.task, actual = response.body<Task>().unstamped())
    }

    /** Verifies that fetching tasks paginates using the modifiedAt/UUID cursor. */
    @Test
    fun getTasksPaginated() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        val first = FakeData.task.copy(uuid = uuid(), modifiedAt = now())
        val second = FakeData.task.copy(uuid = uuid(), modifiedAt = now() + 1.seconds)
        client.post(request = HttpRequest(url = URL.Tasks), body = first)
        client.post(request = HttpRequest(url = URL.Tasks), body = second)

        val firstPageRequest = HttpRequest(url = URL.Tasks, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z", Query.PageSize to "1"))
        val firstPageResponse = client.get(request = firstPageRequest).body<List<Task>>()
        assertEquals(expected = listOf(second), actual = firstPageResponse.unstamped())

        val secondPageRequest = HttpRequest(
            url = URL.Tasks,
            queryMap = mapOf(
                Query.LastSyncUtc to "1970-01-01T00:00:00Z",
                Query.PageSize to "1",
                Query.CursorUtc to firstPageResponse.last().receivedAt.toString(),
                Query.CursorUuid to firstPageResponse.last().uuid.toString()
            )
        )
        assertEquals(expected = listOf(first), actual = client.get(request = secondPageRequest).body<List<Task>>().unstamped())
    }

    /** Verifies that any user with task write permission can update a task created by another user. */
    @Test
    fun upsertTaskCreatedByAnotherUser() = runServerTest {
        installRouting()

        val creatorClient = createClient(token = adminBearerToken.accessToken)
        creatorClient.post(request = HttpRequest(url = URL.Tasks), body = FakeData.task)

        val otherAuth = seedUser(registrationForm = FakeData.registrationForm(username = "other_task_user", permissions = mapOf(PermissionType.TASK to Permission.WRITE)))
        val otherClient = createClient(token = otherAuth.bearer.accessToken)

        val editedTask = FakeData.task.copy(title = "Edited")
        assertEquals(expected = HttpStatusCode.OK, actual = otherClient.post(request = HttpRequest(url = URL.Tasks), body = editedTask).status)
        assertEquals(expected = editedTask, actual = otherClient.ktorGet(urlString = "${URL.Tasks.path}/${FakeData.task.uuid}").body<Task>().unstamped())
    }

    /** Verifies that fetching a single task requires authentication, and that upserting requires task write permission. */
    @Test
    fun taskRoutesRequireAuthenticationAndPermission() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.ktorGet(urlString = "${URL.Tasks.path}/${FakeData.task.uuid}").status)

        // FakeData.account only has TASK -> READ.
        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.get(request = HttpRequest(url = URL.Tasks)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = HttpRequest(url = URL.Tasks), body = FakeData.task).status)
    }

    /** Verifies that reading tasks is forbidden for a user without any task permission. */
    @Test
    fun getTasksRequiresReadPermission() = runServerTest {
        installRouting()

        val noTaskAuth = seedUser(registrationForm = FakeData.registrationForm(username = "no_task_user", permissions = mapOf(PermissionType.USER to Permission.READ)))
        val client = createClient(token = noTaskAuth.bearer.accessToken)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.get(request = HttpRequest(url = URL.Tasks)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.Tasks.path}/${FakeData.task.uuid}").status)
    }

    /** Verifies that a database failure while listing tasks answers 500 rather than an empty list, so a client never takes it as having nothing new to sync. */
    @Test
    fun getTasksDatabaseFailure() = runServerTest {
        installRouting()
        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        database.get().reset()

        assertEquals(expected = HttpStatusCode.InternalServerError, actual = authenticatedClient.get(request = HttpRequest(url = URL.Tasks)).status)
    }

    /** Verifies that fetching tasks with a watermark older than the tombstone retention is refused with 410, so the client runs a full sync. */
    @Test
    fun getTasksWithExpiredWatermarkIsGone() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes

        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.Tasks, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }

    /** Verifies that upserting a task saves a silent notification for the users that can read tasks, carrying the device that made the change. */
    @Test
    fun upsertTaskSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val deviceUuid = uuid()

        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Tasks, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString())), body = FakeData.task).status)

        val notification = dependency.get().useCases.notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK).single()
        assertTrue(actual = notification.silent)
        assertEquals(expected = deviceUuid, actual = notification.authorDeviceUuid)
    }
}
