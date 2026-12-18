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
import com.app.builder.domain.building.Building
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.usecase.notification.getEntityNotifications
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet

class BuildingTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(buildings = true) }
    }

    /** Verifies that fetching buildings requires authentication and reflects previously posted buildings. */
    @Test
    fun getBuildings() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.Buildings)).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val buildingsRequest = HttpRequest(url = URL.Buildings, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val emptyResponse = authenticatedClient.get(request = buildingsRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = emptyResponse.status)
        assertTrue(actual = emptyResponse.body<List<Building>>().isEmpty())

        authenticatedClient.post(request = HttpRequest(url = URL.Buildings), body = FakeData.building)
        val listResponse = authenticatedClient.get(request = buildingsRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = listResponse.status)
        assertEquals(expected = 1, actual = listResponse.body<List<Building>>().size)
    }

    /** Verifies that upserting a building requires authentication and a valid body, and returns the saved building. */
    @Test
    fun upsertBuilding() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Buildings), body = FakeData.building).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val authenticatedRequest = HttpRequest(url = URL.Buildings)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = authenticatedClient.post(request = authenticatedRequest, body = "invalid body").status)

        val response = authenticatedClient.post(request = authenticatedRequest, body = FakeData.building)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = FakeData.building, actual = response.body<Building>().unstamped())
    }

    /** Verifies that a building is accepted without coordinates, and rejected with only one or with out-of-range coordinates. */
    @Test
    fun upsertBuildingValidatesCoordinates() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val request = HttpRequest(url = URL.Buildings)

        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = FakeData.building.copy(latitude = null, longitude = null)).status)
        listOf(
            FakeData.building.copy(longitude = null),
            FakeData.building.copy(latitude = null),
            FakeData.building.copy(latitude = 90.5),
            FakeData.building.copy(longitude = -180.5)
        ).forEach {
            assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = request, body = it).status, message = "$it")
        }
    }

    /** Verifies fetching a single building by UUID: returns the building, 404s when missing, and 400s on a malformed UUID. */
    @Test
    fun getBuilding() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.ktorGet(urlString = "${URL.Buildings.path}/not-a-uuid").status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.ktorGet(urlString = "${URL.Buildings.path}/${uuid()}").status)

        client.post(request = HttpRequest(url = URL.Buildings), body = FakeData.building)
        val response = client.ktorGet(urlString = "${URL.Buildings.path}/${FakeData.building.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = FakeData.building, actual = response.body<Building>().unstamped())
    }

    /** Verifies that fetching buildings paginates using the modifiedAt/UUID cursor. */
    @Test
    fun getBuildingsPaginated() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        val first = FakeData.building.copy(uuid = uuid(), modifiedAt = now())
        val second = FakeData.building.copy(uuid = uuid(), modifiedAt = now() + 1.seconds)
        client.post(request = HttpRequest(url = URL.Buildings), body = first)
        client.post(request = HttpRequest(url = URL.Buildings), body = second)

        val firstPageRequest = HttpRequest(url = URL.Buildings, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z", Query.PageSize to "1"))
        val firstPageResponse = client.get(request = firstPageRequest).body<List<Building>>()
        assertEquals(expected = listOf(second), actual = firstPageResponse.unstamped())

        val secondPageRequest = HttpRequest(
            url = URL.Buildings,
            queryMap = mapOf(
                Query.LastSyncUtc to "1970-01-01T00:00:00Z",
                Query.PageSize to "1",
                Query.CursorUtc to firstPageResponse.last().receivedAt.toString(),
                Query.CursorUuid to firstPageResponse.last().uuid.toString()
            )
        )
        assertEquals(expected = listOf(first), actual = client.get(request = secondPageRequest).body<List<Building>>().unstamped())
    }

    /** Verifies that any user granted the edition of every building can update a building created by another user. */
    @Test
    fun upsertBuildingCreatedByAnotherUser() = runServerTest {
        installRouting()

        val creatorClient = createClient(token = adminBearerToken.accessToken)
        creatorClient.post(request = HttpRequest(url = URL.Buildings), body = FakeData.building)

        val otherAuth = seedUser(registrationForm = FakeData.registrationForm(username = "other_building_user", permissions = mapOf(PermissionType.BUILDING to PermissionType.BUILDING.full)))
        val otherClient = createClient(token = otherAuth.bearer.accessToken)

        val editedBuilding = FakeData.building.copy(name = "Edited")
        assertEquals(expected = HttpStatusCode.OK, actual = otherClient.post(request = HttpRequest(url = URL.Buildings), body = editedBuilding).status)
        assertEquals(expected = editedBuilding, actual = otherClient.ktorGet(urlString = "${URL.Buildings.path}/${FakeData.building.uuid}").body<Building>().unstamped())
    }

    /** Verifies that fetching a single building requires authentication, and that a user only reading buildings can't upsert one. */
    @Test
    fun buildingRoutesRequireAuthenticationAndPermission() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.ktorGet(urlString = "${URL.Buildings.path}/${FakeData.building.uuid}").status)

        // FakeData.account only reads buildings.
        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.get(request = HttpRequest(url = URL.Buildings)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = HttpRequest(url = URL.Buildings), body = FakeData.building).status)
    }

    /** Verifies that reading buildings is forbidden for a user without any building permission. */
    @Test
    fun getBuildingsRequiresReadPermission() = runServerTest {
        installRouting()

        val noBuildingAuth = seedUser(registrationForm = FakeData.registrationForm(username = "no_building_user", permissions = mapOf(PermissionType.USER to PermissionType.USER.readOnly)))
        val client = createClient(token = noBuildingAuth.bearer.accessToken)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.get(request = HttpRequest(url = URL.Buildings)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.Buildings.path}/${FakeData.building.uuid}").status)
    }

    /** Verifies that a user reading only its own buildings lists and gets the buildings it is linked to, and is refused any other building. */
    @Test
    fun userReadingItsOwnBuildingsReachesOnlyThose() = runServerTest {
        ServerFlags.set { it.copy(buildingUsers = true) }
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val otherBuilding = FakeData.building.copy(uuid = uuid(), name = "Other")
        listOf(FakeData.building, otherBuilding).forEach {
            assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Buildings), body = it).status)
        }

        val auth = seedUser(registrationForm = FakeData.registrationForm(username = "own_building_reader", permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE))))
        val client = createClient(token = auth.bearer.accessToken)
        assertTrue(actual = client.get(request = HttpRequest(url = URL.Buildings)).body<List<Building>>().isEmpty())
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.Buildings.path}/${FakeData.building.uuid}").status)

        assertEquals(
            expected = HttpStatusCode.OK,
            actual = adminClient.post(request = HttpRequest(url = URL.BuildingUsers), body = BuildingUser(buildingUuid = FakeData.building.uuid, userUuid = auth.user.uuid)).status
        )

        assertEquals(expected = listOf(element = FakeData.building), actual = client.get(request = HttpRequest(url = URL.Buildings)).body<List<Building>>().unstamped())
        assertEquals(expected = FakeData.building, actual = client.ktorGet(urlString = "${URL.Buildings.path}/${FakeData.building.uuid}").body<Building>().unstamped())
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.Buildings.path}/${otherBuilding.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.Buildings.path}/${uuid()}").status)
        assertEquals(expected = 2, actual = adminClient.get(request = HttpRequest(url = URL.Buildings)).body<List<Building>>().size)
    }

    /** Verifies that creating a building links it to its creator when the creator reads only its own buildings, and to no user when the creator reads every building. */
    @Test
    fun createBuildingLinksACreatorReadingItsOwnBuildings() = runServerTest {
        ServerFlags.set { it.copy(buildingUsers = true) }
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.ALL))
        val auth = seedUser(registrationForm = FakeData.registrationForm(username = "own_building_creator", permissions = permissions))
        val client = createClient(token = auth.bearer.accessToken)

        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Buildings), body = FakeData.building).status)
        assertEquals(expected = listOf(element = FakeData.building), actual = client.get(request = HttpRequest(url = URL.Buildings)).body<List<Building>>().unstamped())
        val link = BuildingUser(buildingUuid = FakeData.building.uuid, userUuid = auth.user.uuid)
        assertEquals(expected = link.userUuid, actual = adminClient.ktorGet(urlString = "${URL.BuildingUsers.path}/${link.uuid}").body<BuildingUser>().userUuid)

        val created = FakeData.building.copy(uuid = uuid(), name = "Created")
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = HttpRequest(url = URL.Buildings), body = created).status)
        val adminLink = BuildingUser(buildingUuid = created.uuid, userUuid = FakeData.adminUser.uuid)
        assertEquals(expected = HttpStatusCode.NotFound, actual = adminClient.ktorGet(urlString = "${URL.BuildingUsers.path}/${adminLink.uuid}").status)
    }

    /** Verifies that a user granted the edition and deletion of its own buildings changes and deletes a building it is linked to, but can't change or delete any other building, nor create one. */
    @Test
    fun userWritingItsOwnBuildingsOnlyWritesThose() = runServerTest {
        ServerFlags.set { it.copy(buildingUsers = true) }
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val request = HttpRequest(url = URL.Buildings)
        val otherBuilding = FakeData.building.copy(uuid = uuid(), name = "Other")
        listOf(FakeData.building, otherBuilding).forEach {
            assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = request, body = it).status)
        }
        val permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.EDIT to PermissionScope.MINE, PermissionAction.DELETE to PermissionScope.MINE))
        val auth = seedUser(registrationForm = FakeData.registrationForm(username = "own_building_writer", permissions = permissions))
        val client = createClient(token = auth.bearer.accessToken)
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = adminClient.post(request = HttpRequest(url = URL.BuildingUsers), body = BuildingUser(buildingUuid = FakeData.building.uuid, userUuid = auth.user.uuid)).status
        )

        val edited = FakeData.building.copy(name = "Edited")
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = edited).status)
        assertEquals(expected = edited, actual = client.ktorGet(urlString = "${URL.Buildings.path}/${edited.uuid}").body<Building>().unstamped())
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = request, body = otherBuilding.copy(name = "Edited")).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = request, body = otherBuilding.copy(deletedAt = now())).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = request, body = FakeData.building.copy(uuid = uuid())).status)
        assertEquals(expected = otherBuilding, actual = adminClient.ktorGet(urlString = "${URL.Buildings.path}/${otherBuilding.uuid}").body<Building>().unstamped())

        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = edited.copy(deletedAt = now())).status)
    }

    /** Verifies that a building is created, changed and deleted only by a user granted the matching action, and that sending a stored building again unchanged takes the creation. */
    @Test
    fun upsertBuildingRequiresTheActionOfTheWrite() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.Buildings)
        val stored = FakeData.building.copy(uuid = uuid(), name = "Stored")
        assertEquals(expected = HttpStatusCode.OK, actual = createClient(token = adminBearerToken.accessToken).post(request = request, body = stored).status)

        val cases = listOf(
            PermissionAction.CREATE to listOf(HttpStatusCode.OK, HttpStatusCode.OK, HttpStatusCode.Forbidden, HttpStatusCode.Forbidden),
            PermissionAction.EDIT to listOf(HttpStatusCode.Forbidden, HttpStatusCode.Forbidden, HttpStatusCode.OK, HttpStatusCode.Forbidden),
            PermissionAction.DELETE to listOf(HttpStatusCode.Forbidden, HttpStatusCode.Forbidden, HttpStatusCode.Forbidden, HttpStatusCode.OK)
        )
        cases.forEach { [action, expected] ->
            val auth = seedUser(registrationForm = FakeData.registrationForm(username = "building_$action", permissions = mapOf(PermissionType.BUILDING to mapOf(action to PermissionScope.ALL))))
            val client = createClient(token = auth.bearer.accessToken)
            val current = createClient(token = adminBearerToken.accessToken).ktorGet(urlString = "${URL.Buildings.path}/${stored.uuid}").body<Building>()
            val actual = listOf(
                client.post(request = request, body = FakeData.building.copy(uuid = uuid())).status,
                client.post(request = request, body = current).status,
                client.post(request = request, body = current.copy(name = "$action")).status,
                client.post(request = request, body = current.copy(deletedAt = now())).status
            )
            assertEquals(expected = expected, actual = actual, message = "$action")
        }
    }

    /** Verifies that a database failure while listing buildings answers 500 rather than an empty list, so a client never takes it as having nothing new to sync. */
    @Test
    fun getBuildingsDatabaseFailure() = runServerTest {
        installRouting()
        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        database.get().reset()

        assertEquals(expected = HttpStatusCode.InternalServerError, actual = authenticatedClient.get(request = HttpRequest(url = URL.Buildings)).status)
    }

    /** Verifies that fetching buildings with a watermark older than the tombstone retention is refused with 410, so the client runs a full sync. */
    @Test
    fun getBuildingsWithExpiredWatermarkIsGone() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes

        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.Buildings, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }

    /** Verifies that upserting a building saves a silent notification for the users that can read buildings, carrying the device that made the change. */
    @Test
    fun upsertBuildingSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val deviceUuid = uuid()

        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Buildings, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString())), body = FakeData.building).status)

        val notification = dependency.get().useCases.notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.BUILDING).single()
        assertTrue(actual = notification.silent)
        assertEquals(expected = deviceUuid, actual = notification.authorDeviceUuid)
    }
}
