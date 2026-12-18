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
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.usecase.notification.getEntityNotifications
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet

class EquipmentTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(equipments = true) }
    }

    /** Verifies that fetching equipments requires authentication and reflects previously posted equipments. */
    @Test
    fun getEquipments() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.Equipments)).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val equipmentsRequest = HttpRequest(url = URL.Equipments, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val emptyResponse = authenticatedClient.get(request = equipmentsRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = emptyResponse.status)
        assertTrue(actual = emptyResponse.body<List<Equipment>>().isEmpty())

        authenticatedClient.post(request = HttpRequest(url = URL.Equipments), body = FakeData.equipment)
        val listResponse = authenticatedClient.get(request = equipmentsRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = listResponse.status)
        assertEquals(expected = 1, actual = listResponse.body<List<Equipment>>().size)
    }

    /** Verifies that upserting an equipment requires authentication and a valid body, and returns the saved equipment. */
    @Test
    fun upsertEquipment() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Equipments), body = FakeData.equipment).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val authenticatedRequest = HttpRequest(url = URL.Equipments)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = authenticatedClient.post(request = authenticatedRequest, body = "invalid body").status)

        val response = authenticatedClient.post(request = authenticatedRequest, body = FakeData.equipment)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = FakeData.equipment, actual = response.body<Equipment>().unstamped())
    }

    /** Verifies fetching a single equipment by UUID: returns the equipment, 404s when missing, and 400s on a malformed UUID. */
    @Test
    fun getEquipment() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.ktorGet(urlString = "${URL.Equipments.path}/not-a-uuid").status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.ktorGet(urlString = "${URL.Equipments.path}/${uuid()}").status)

        client.post(request = HttpRequest(url = URL.Equipments), body = FakeData.equipment)
        val response = client.ktorGet(urlString = "${URL.Equipments.path}/${FakeData.equipment.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = FakeData.equipment, actual = response.body<Equipment>().unstamped())
    }

    /** Verifies that fetching equipments paginates using the modifiedAt/UUID cursor. */
    @Test
    fun getEquipmentsPaginated() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        val first = FakeData.equipment.copy(uuid = uuid(), modifiedAt = now())
        val second = FakeData.equipment.copy(uuid = uuid(), modifiedAt = now() + 1.seconds)
        client.post(request = HttpRequest(url = URL.Equipments), body = first)
        client.post(request = HttpRequest(url = URL.Equipments), body = second)

        val firstPageRequest = HttpRequest(url = URL.Equipments, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z", Query.PageSize to "1"))
        val firstPageResponse = client.get(request = firstPageRequest).body<List<Equipment>>()
        assertEquals(expected = listOf(second), actual = firstPageResponse.unstamped())

        val secondPageRequest = HttpRequest(
            url = URL.Equipments,
            queryMap = mapOf(
                Query.LastSyncUtc to "1970-01-01T00:00:00Z",
                Query.PageSize to "1",
                Query.CursorUtc to firstPageResponse.last().receivedAt.toString(),
                Query.CursorUuid to firstPageResponse.last().uuid.toString()
            )
        )
        assertEquals(expected = listOf(first), actual = client.get(request = secondPageRequest).body<List<Equipment>>().unstamped())
    }

    /** Verifies that any user granted the edition of every equipment can update an equipment created by another user. */
    @Test
    fun upsertEquipmentCreatedByAnotherUser() = runServerTest {
        installRouting()

        val creatorClient = createClient(token = adminBearerToken.accessToken)
        creatorClient.post(request = HttpRequest(url = URL.Equipments), body = FakeData.equipment)

        val otherAuth = seedUser(registrationForm = FakeData.registrationForm(username = "other_equipment_user", permissions = mapOf(PermissionType.EQUIPMENT to PermissionType.EQUIPMENT.full)))
        val otherClient = createClient(token = otherAuth.bearer.accessToken)

        val editedEquipment = FakeData.equipment.copy(name = "Edited")
        assertEquals(expected = HttpStatusCode.OK, actual = otherClient.post(request = HttpRequest(url = URL.Equipments), body = editedEquipment).status)
        assertEquals(expected = editedEquipment, actual = otherClient.ktorGet(urlString = "${URL.Equipments.path}/${FakeData.equipment.uuid}").body<Equipment>().unstamped())
    }

    /** Verifies that fetching a single equipment requires authentication, and that a user only reading equipments can't upsert one. */
    @Test
    fun equipmentRoutesRequireAuthenticationAndPermission() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.ktorGet(urlString = "${URL.Equipments.path}/${FakeData.equipment.uuid}").status)

        // FakeData.account only reads equipments.
        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.get(request = HttpRequest(url = URL.Equipments)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = HttpRequest(url = URL.Equipments), body = FakeData.equipment).status)
    }

    /** Verifies that reading equipments is forbidden for a user without any equipment permission. */
    @Test
    fun getEquipmentsRequiresReadPermission() = runServerTest {
        installRouting()

        val noEquipmentAuth = seedUser(registrationForm = FakeData.registrationForm(username = "no_equipment_user", permissions = mapOf(PermissionType.USER to PermissionType.USER.readOnly)))
        val client = createClient(token = noEquipmentAuth.bearer.accessToken)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.get(request = HttpRequest(url = URL.Equipments)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.Equipments.path}/${FakeData.equipment.uuid}").status)
    }

    /** Verifies that a user reading only its own equipments lists and gets the equipments it is linked to, and is refused any other equipment. */
    @Test
    fun userReadingItsOwnEquipmentsReachesOnlyThose() = runServerTest {
        ServerFlags.set { it.copy(equipmentUsers = true) }
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val otherEquipment = FakeData.equipment.copy(uuid = uuid(), name = "Other")
        listOf(FakeData.equipment, otherEquipment).forEach {
            assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Equipments), body = it).status)
        }

        val auth = seedUser(registrationForm = FakeData.registrationForm(username = "own_equipment_reader", permissions = mapOf(PermissionType.EQUIPMENT to mapOf(PermissionAction.READ to PermissionScope.MINE))))
        val client = createClient(token = auth.bearer.accessToken)
        assertTrue(actual = client.get(request = HttpRequest(url = URL.Equipments)).body<List<Equipment>>().isEmpty())
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.Equipments.path}/${FakeData.equipment.uuid}").status)

        assertEquals(
            expected = HttpStatusCode.OK,
            actual = adminClient.post(request = HttpRequest(url = URL.EquipmentUsers), body = EquipmentUser(equipmentUuid = FakeData.equipment.uuid, userUuid = auth.user.uuid)).status
        )

        assertEquals(expected = listOf(element = FakeData.equipment), actual = client.get(request = HttpRequest(url = URL.Equipments)).body<List<Equipment>>().unstamped())
        assertEquals(expected = FakeData.equipment, actual = client.ktorGet(urlString = "${URL.Equipments.path}/${FakeData.equipment.uuid}").body<Equipment>().unstamped())
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.Equipments.path}/${otherEquipment.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.Equipments.path}/${uuid()}").status)
        assertEquals(expected = 2, actual = adminClient.get(request = HttpRequest(url = URL.Equipments)).body<List<Equipment>>().size)
    }

    /** Verifies that creating an equipment links it to its creator when the creator reads only its own equipments, and to no user when the creator reads every equipment. */
    @Test
    fun createEquipmentLinksACreatorReadingItsOwnEquipments() = runServerTest {
        ServerFlags.set { it.copy(equipmentUsers = true) }
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val permissions = mapOf(PermissionType.EQUIPMENT to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.ALL))
        val auth = seedUser(registrationForm = FakeData.registrationForm(username = "own_equipment_creator", permissions = permissions))
        val client = createClient(token = auth.bearer.accessToken)

        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Equipments), body = FakeData.equipment).status)
        assertEquals(expected = listOf(element = FakeData.equipment), actual = client.get(request = HttpRequest(url = URL.Equipments)).body<List<Equipment>>().unstamped())
        val link = EquipmentUser(equipmentUuid = FakeData.equipment.uuid, userUuid = auth.user.uuid)
        assertEquals(expected = link.userUuid, actual = adminClient.ktorGet(urlString = "${URL.EquipmentUsers.path}/${link.uuid}").body<EquipmentUser>().userUuid)

        val created = FakeData.equipment.copy(uuid = uuid(), name = "Created")
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Equipments), body = created).status)
        val adminLink = EquipmentUser(equipmentUuid = created.uuid, userUuid = FakeData.adminUser.uuid)
        assertEquals(expected = HttpStatusCode.NotFound, actual = adminClient.ktorGet(urlString = "${URL.EquipmentUsers.path}/${adminLink.uuid}").status)
    }

    /** Verifies that a user granted the edition and deletion of its own equipments changes and deletes an equipment it is linked to, but can't change or delete any other equipment, nor create one. */
    @Test
    fun userWritingItsOwnEquipmentsOnlyWritesThose() = runServerTest {
        ServerFlags.set { it.copy(equipmentUsers = true) }
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val request = HttpRequest(url = URL.Equipments)
        val otherEquipment = FakeData.equipment.copy(uuid = uuid(), name = "Other")
        listOf(FakeData.equipment, otherEquipment).forEach {
            assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = request, body = it).status)
        }
        val permissions = mapOf(PermissionType.EQUIPMENT to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.EDIT to PermissionScope.MINE, PermissionAction.DELETE to PermissionScope.MINE))
        val auth = seedUser(registrationForm = FakeData.registrationForm(username = "own_equipment_writer", permissions = permissions))
        val client = createClient(token = auth.bearer.accessToken)
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = adminClient.post(request = HttpRequest(url = URL.EquipmentUsers), body = EquipmentUser(equipmentUuid = FakeData.equipment.uuid, userUuid = auth.user.uuid)).status
        )

        val edited = FakeData.equipment.copy(name = "Edited")
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = edited).status)
        assertEquals(expected = edited, actual = client.ktorGet(urlString = "${URL.Equipments.path}/${edited.uuid}").body<Equipment>().unstamped())
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = request, body = otherEquipment.copy(name = "Edited")).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = request, body = otherEquipment.copy(deletedAt = now())).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = request, body = FakeData.equipment.copy(uuid = uuid())).status)
        assertEquals(expected = otherEquipment, actual = adminClient.ktorGet(urlString = "${URL.Equipments.path}/${otherEquipment.uuid}").body<Equipment>().unstamped())

        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = edited.copy(deletedAt = now())).status)
    }

    /** Verifies that an equipment is created, changed and deleted only by a user granted the matching action, and that sending a stored equipment again unchanged takes the creation. */
    @Test
    fun upsertEquipmentRequiresTheActionOfTheWrite() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.Equipments)
        val stored = FakeData.equipment.copy(uuid = uuid(), name = "Stored")
        assertEquals(expected = HttpStatusCode.OK, actual = createClient(token = adminBearerToken.accessToken).post(request = request, body = stored).status)

        val cases = listOf(
            PermissionAction.CREATE to listOf(HttpStatusCode.OK, HttpStatusCode.OK, HttpStatusCode.Forbidden, HttpStatusCode.Forbidden),
            PermissionAction.EDIT to listOf(HttpStatusCode.Forbidden, HttpStatusCode.Forbidden, HttpStatusCode.OK, HttpStatusCode.Forbidden),
            PermissionAction.DELETE to listOf(HttpStatusCode.Forbidden, HttpStatusCode.Forbidden, HttpStatusCode.Forbidden, HttpStatusCode.OK)
        )
        cases.forEach { [action, expected] ->
            val auth = seedUser(registrationForm = FakeData.registrationForm(username = "equipment_$action", permissions = mapOf(PermissionType.EQUIPMENT to mapOf(action to PermissionScope.ALL))))
            val client = createClient(token = auth.bearer.accessToken)
            val current = createClient(token = adminBearerToken.accessToken).ktorGet(urlString = "${URL.Equipments.path}/${stored.uuid}").body<Equipment>()
            val actual = listOf(
                client.post(request = request, body = FakeData.equipment.copy(uuid = uuid())).status,
                client.post(request = request, body = current).status,
                client.post(request = request, body = current.copy(name = "$action")).status,
                client.post(request = request, body = current.copy(deletedAt = now())).status
            )
            assertEquals(expected = expected, actual = actual, message = "$action")
        }
    }

    /** Verifies that a database failure while listing equipments answers 500 rather than an empty list, so a client never takes it as having nothing new to sync. */
    @Test
    fun getEquipmentsDatabaseFailure() = runServerTest {
        installRouting()
        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        database.get().reset()

        assertEquals(expected = HttpStatusCode.InternalServerError, actual = authenticatedClient.get(request = HttpRequest(url = URL.Equipments)).status)
    }

    /** Verifies that fetching equipments with a watermark older than the tombstone retention is refused with 410, so the client runs a full sync. */
    @Test
    fun getEquipmentsWithExpiredWatermarkIsGone() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes

        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.Equipments, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }

    /** Verifies that upserting an equipment saves a silent notification for the users that can read equipments, carrying the device that made the change. */
    @Test
    fun upsertEquipmentSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val deviceUuid = uuid()

        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Equipments, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString())), body = FakeData.equipment).status)

        val notification = dependency.get().useCases.notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.EQUIPMENT).single()
        assertTrue(actual = notification.silent)
        assertEquals(expected = deviceUuid, actual = notification.authorDeviceUuid)
    }
}
