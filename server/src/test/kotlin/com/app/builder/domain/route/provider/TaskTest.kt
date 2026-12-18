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
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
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

    /** Verifies that any user granted the edition of tasks can update a task created by another user. */
    @Test
    fun upsertTaskCreatedByAnotherUser() = runServerTest {
        installRouting()

        val creatorClient = createClient(token = adminBearerToken.accessToken)
        creatorClient.post(request = HttpRequest(url = URL.Tasks), body = FakeData.task)

        val otherAuth = seedUser(registrationForm = FakeData.registrationForm(username = "other_task_user", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.full)))
        val otherClient = createClient(token = otherAuth.bearer.accessToken)

        val editedTask = FakeData.task.copy(title = "Edited")
        assertEquals(expected = HttpStatusCode.OK, actual = otherClient.post(request = HttpRequest(url = URL.Tasks), body = editedTask).status)
        assertEquals(expected = editedTask, actual = otherClient.ktorGet(urlString = "${URL.Tasks.path}/${FakeData.task.uuid}").body<Task>().unstamped())
    }

    /** Verifies that fetching a single task requires authentication, and that a user only reading tasks can't upsert one. */
    @Test
    fun taskRoutesRequireAuthenticationAndPermission() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.ktorGet(urlString = "${URL.Tasks.path}/${FakeData.task.uuid}").status)

        // FakeData.account only reads tasks.
        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.get(request = HttpRequest(url = URL.Tasks)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = HttpRequest(url = URL.Tasks), body = FakeData.task).status)
    }

    /** Verifies that reading tasks is forbidden for a user without any task permission. */
    @Test
    fun getTasksRequiresReadPermission() = runServerTest {
        installRouting()

        createClient(token = adminBearerToken.accessToken).post(request = HttpRequest(url = URL.Tasks), body = FakeData.task)
        val noTaskAuth = seedUser(registrationForm = FakeData.registrationForm(username = "no_task_user", permissions = mapOf(PermissionType.USER to PermissionType.USER.readOnly)))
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

    /** The permissions of an account that reads, creates, edits and deletes only the tasks assigned to its user. */
    private val ownTaskPermissions = mapOf(PermissionType.TASK to PermissionType.TASK.full.mapValues { PermissionScope.MINE })

    /** Verifies that a user granted the task actions on its own tasks reads the tasks assigned to it, alone, from the list and by UUID. */
    @Test
    fun ownScopeReadsOnlyAssignedTasks() = runServerTest {
        installRouting()
        val userAuth = seedUser(registrationForm = FakeData.registrationForm(username = "own_task_user", permissions = ownTaskPermissions))
        val ownTask = Task(title = "Own", userUuid = userAuth.user.uuid)
        val otherTask = Task(title = "Other", userUuid = FakeData.adminUser.uuid)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        listOf(FakeData.task, ownTask, otherTask).forEach { adminClient.post(request = HttpRequest(url = URL.Tasks), body = it) }

        val userClient = createClient(token = userAuth.bearer.accessToken)
        assertEquals(expected = listOf(ownTask), actual = userClient.get(request = HttpRequest(url = URL.Tasks)).body<List<Task>>().unstamped())
        assertEquals(expected = ownTask, actual = userClient.ktorGet(urlString = "${URL.Tasks.path}/${ownTask.uuid}").body<Task>().unstamped())
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.ktorGet(urlString = "${URL.Tasks.path}/${otherTask.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.ktorGet(urlString = "${URL.Tasks.path}/${FakeData.task.uuid}").status)

        assertEquals(expected = 3, actual = adminClient.get(request = HttpRequest(url = URL.Tasks)).body<List<Task>>().size)
    }

    /** Verifies that a user granted the task actions on its own tasks creates, edits, deletes and restores a task assigned to it, but can't assign it to another user or create a task assigned to another user. */
    @Test
    fun ownScopeWritesOnlyAssignedTasks() = runServerTest {
        installRouting()
        val userAuth = seedUser(registrationForm = FakeData.registrationForm(username = "own_task_user", permissions = ownTaskPermissions))
        val userClient = createClient(token = userAuth.bearer.accessToken)
        val request = HttpRequest(url = URL.Tasks)
        val ownTask = Task(title = "Own", userUuid = userAuth.user.uuid)

        assertEquals(expected = HttpStatusCode.OK, actual = userClient.post(request = request, body = ownTask).status)
        val editedTask = ownTask.copy(title = "Edited", state = Task.State.COMPLETE, modifiedAt = now() + 1.seconds)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.post(request = request, body = editedTask).status)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = request, body = editedTask.copy(userUuid = FakeData.adminUser.uuid)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = request, body = Task(title = "Other", userUuid = FakeData.adminUser.uuid)).status)

        val deletedTask = editedTask.copy(deletedAt = now(), modifiedAt = now() + 2.seconds)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.post(request = request, body = deletedTask).status)
        val restoredTask = deletedTask.copy(deletedAt = null, modifiedAt = now() + 3.seconds)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.post(request = request, body = restoredTask).status)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = restoredTask, actual = adminClient.ktorGet(urlString = "${URL.Tasks.path}/${ownTask.uuid}").body<Task>().unstamped())
    }

    /** Verifies that a user granted the task actions on its own tasks can't assign to itself a task assigned to another user, and that a user granted only to edit its own tasks neither creates nor deletes one. */
    @Test
    fun ownScopeTakesNoTask() = runServerTest {
        installRouting()
        val userAuth = seedUser(registrationForm = FakeData.registrationForm(username = "own_task_user", permissions = ownTaskPermissions))
        val editorAuth = seedUser(
            registrationForm = FakeData.registrationForm(
                username = "own_task_editor",
                permissions = mapOf(PermissionType.TASK to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.EDIT to PermissionScope.MINE))
            )
        )
        val otherTask = Task(title = "Other", userUuid = FakeData.adminUser.uuid)
        val editorTask = Task(title = "Editor", userUuid = editorAuth.user.uuid)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        listOf(FakeData.task, otherTask, editorTask).forEach { adminClient.post(request = HttpRequest(url = URL.Tasks), body = it) }

        val request = HttpRequest(url = URL.Tasks)
        val userClient = createClient(token = userAuth.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = request, body = FakeData.task.copy(userUuid = userAuth.user.uuid, modifiedAt = now() + 1.seconds)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = request, body = otherTask.copy(userUuid = userAuth.user.uuid, modifiedAt = now() + 1.seconds)).status)
        assertEquals(expected = otherTask, actual = adminClient.ktorGet(urlString = "${URL.Tasks.path}/${otherTask.uuid}").body<Task>().unstamped())

        val editorClient = createClient(token = editorAuth.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = editorClient.post(request = request, body = editorTask.copy(state = Task.State.COMPLETE, modifiedAt = now() + 1.seconds)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = editorClient.post(request = request, body = editorTask.copy(deletedAt = now(), modifiedAt = now() + 2.seconds)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = editorClient.post(request = request, body = Task(title = "New", userUuid = editorAuth.user.uuid)).status)
    }

    /** Verifies that upserting a task saves a notification for the user it is assigned to, and for no other user that reads only its own tasks. */
    @Test
    fun upsertAssignedTaskNotifiesItsUser() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val notificationsUseCases = dependency.get().useCases.notificationsUseCases
        val assigned = seedUser(registrationForm = FakeData.registrationForm(username = "assigned_task_user", permissions = ownTaskPermissions))
        val other = seedUser(registrationForm = FakeData.registrationForm(username = "other_task_user", permissions = ownTaskPermissions))

        val client = createClient(token = adminBearerToken.accessToken)
        val request = HttpRequest(url = URL.Tasks, headerMap = mapOf(Header.DeviceUuid to uuid().toString()))
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = FakeData.task.copy(userUuid = assigned.user.uuid)).status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = Task(title = "Admin", userUuid = FakeData.adminUser.uuid)).status)

        assertEquals(expected = 1, actual = notificationsUseCases.getEntityNotifications(userUuid = assigned.user.uuid, entityType = EntityType.TASK).size)
        assertTrue(actual = notificationsUseCases.getEntityNotifications(userUuid = other.user.uuid, entityType = EntityType.TASK).isEmpty())
    }
}
