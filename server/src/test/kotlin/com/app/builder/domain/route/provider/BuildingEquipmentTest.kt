package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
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
import com.app.builder.domain.buildingequipment.BuildingEquipment
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.usecase.notification.getEntityNotifications
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet

class BuildingEquipmentTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(buildingEquipments = true) }
    }

    /** Verifies that fetching building equipments requires authentication and returns the posted building equipments. */
    @Test
    fun getBuildingEquipments() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.BuildingEquipments)).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val linksRequest = HttpRequest(url = URL.BuildingEquipments, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val emptyResponse = authenticatedClient.get(request = linksRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = emptyResponse.status)
        assertTrue(actual = emptyResponse.body<List<BuildingEquipment>>().isEmpty())

        assertEquals(expected = HttpStatusCode.OK, actual = authenticatedClient.post(request = HttpRequest(url = URL.BuildingEquipments), body = FakeData.buildingEquipment).status)
        assertEquals(expected = listOf(element = FakeData.buildingEquipment), actual = authenticatedClient.get(request = linksRequest).body<List<BuildingEquipment>>().unstamped())
        assertEquals(expected = FakeData.buildingEquipment, actual = authenticatedClient.ktorGet(urlString = "${URL.BuildingEquipments.path}/${FakeData.buildingEquipment.uuid}").body<BuildingEquipment>().unstamped())
    }

    /** Verifies that reading building equipments requires the building read permission, and writing them the building link permission together with the equipment read permission. */
    @Test
    fun permissions() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.BuildingEquipments)
        val equipmentReader = PermissionType.EQUIPMENT to PermissionType.EQUIPMENT.readOnly

        val cases = listOf(
            "equipments" to mapOf(PermissionType.EQUIPMENT to PermissionType.EQUIPMENT.full) to (HttpStatusCode.Forbidden to HttpStatusCode.Forbidden),
            "building_reader" to mapOf(PermissionType.BUILDING to PermissionType.BUILDING.readOnly, equipmentReader) to (HttpStatusCode.OK to HttpStatusCode.Forbidden),
            "building_user_linker" to mapOf(PermissionType.BUILDING to PermissionType.BUILDING.full - PermissionAction.LINK, equipmentReader) to (HttpStatusCode.OK to HttpStatusCode.Forbidden),
            "building_linker" to mapOf(PermissionType.BUILDING to PermissionType.BUILDING.full) to (HttpStatusCode.OK to HttpStatusCode.Forbidden),
            "building_linker_and_equipment_reader" to mapOf(PermissionType.BUILDING to mapOf(PermissionAction.LINK to PermissionScope.ALL), equipmentReader) to (HttpStatusCode.Forbidden to HttpStatusCode.OK)
        )
        cases.forEach { [user, expected] ->
            val [username, permissions] = user
            val auth = seedUser(registrationForm = FakeData.registrationForm(username = username, permissions = permissions))
            val client = createClient(token = auth.bearer.accessToken)
            val actual = client.get(request = request).status to client.post(request = request, body = FakeData.buildingEquipment).status
            assertEquals(expected = expected, actual = actual, message = username)
        }
    }

    /** Verifies that a user granted the building read and link permissions on its own buildings only lists, gets and writes the building equipments of the buildings it is linked to, and is refused the ones of any other building. */
    @Test
    fun buildingEquipmentsOfOwnBuildings() = runServerTest {
        ServerFlags.set { it.copy(buildingUsers = true) }
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val permissions = mapOf(
            PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.LINK to PermissionScope.MINE),
            PermissionType.EQUIPMENT to PermissionType.EQUIPMENT.readOnly
        )
        val auth = seedUser(registrationForm = FakeData.registrationForm(username = "own_building_linker", permissions = permissions))
        val client = createClient(token = auth.bearer.accessToken)
        val request = HttpRequest(url = URL.BuildingEquipments)
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = adminClient.post(request = HttpRequest(url = URL.BuildingUsers), body = BuildingUser(buildingUuid = FakeData.building.uuid, userUuid = auth.user.uuid)).status
        )
        val otherBuildingLink = FakeData.buildingEquipment.copy(buildingUuid = uuid())
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = request, body = otherBuildingLink).status)

        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = FakeData.buildingEquipment).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = request, body = otherBuildingLink.copy(deletedAt = now())).status)

        assertEquals(expected = listOf(element = FakeData.buildingEquipment), actual = client.get(request = request).body<List<BuildingEquipment>>().unstamped())
        assertEquals(expected = HttpStatusCode.OK, actual = client.ktorGet(urlString = "${URL.BuildingEquipments.path}/${FakeData.buildingEquipment.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.BuildingEquipments.path}/${otherBuildingLink.uuid}").status)
    }

    /** Verifies that a database failure while listing building equipments answers 500. */
    @Test
    fun getBuildingEquipmentsDatabaseFailure() = runServerTest {
        installRouting()
        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        database.get().reset()

        assertEquals(expected = HttpStatusCode.InternalServerError, actual = authenticatedClient.get(request = HttpRequest(url = URL.BuildingEquipments)).status)
    }

    /** Verifies that fetching building equipments with a watermark older than the tombstone retention is refused with 410, so the client runs a full sync. */
    @Test
    fun getBuildingEquipmentsWithExpiredWatermarkIsGone() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes

        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.BuildingEquipments, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }

    /** Verifies that upserting a building equipment saves a silent notification for the users that can read building equipments, carrying the device that made the change. */
    @Test
    fun upsertBuildingEquipmentSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val deviceUuid = uuid()

        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.BuildingEquipments, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString())), body = FakeData.buildingEquipment).status)

        val notification = dependency.get().useCases.notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.BUILDING_EQUIPMENT).single()
        assertTrue(actual = notification.silent)
        assertEquals(expected = deviceUuid, actual = notification.authorDeviceUuid)
    }
}
