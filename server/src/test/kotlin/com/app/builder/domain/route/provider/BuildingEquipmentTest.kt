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
import com.app.builder.domain.permission.Permission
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

    /** Verifies that reading building equipments requires the building equipment read permission and writing them its write permission, whatever the building and equipment permissions are. */
    @Test
    fun permissions() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.BuildingEquipments)

        val cases = listOf(
            "buildings_and_equipments" to mapOf(PermissionType.BUILDING to Permission.WRITE, PermissionType.EQUIPMENT to Permission.WRITE) to (HttpStatusCode.Forbidden to HttpStatusCode.Forbidden),
            "link_reader" to mapOf(PermissionType.BUILDING_EQUIPMENT to Permission.READ) to (HttpStatusCode.OK to HttpStatusCode.Forbidden),
            "link_writer" to mapOf(PermissionType.BUILDING_EQUIPMENT to Permission.WRITE) to (HttpStatusCode.OK to HttpStatusCode.OK)
        )
        cases.forEach { [user, expected] ->
            val [username, permissions] = user
            val auth = seedUser(registrationForm = FakeData.registrationForm(username = username, permissions = permissions))
            val client = createClient(token = auth.bearer.accessToken)
            val actual = client.get(request = request).status to client.post(request = request, body = FakeData.buildingEquipment).status
            assertEquals(expected = expected, actual = actual, message = username)
        }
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
