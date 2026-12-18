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
import com.app.builder.domain.buildingmaterial.BuildingMaterial
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.usecase.notification.getEntityNotifications
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet

class BuildingMaterialTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(buildingMaterials = true) }
    }

    /** Verifies that fetching building materials requires authentication and returns the posted building materials. */
    @Test
    fun getBuildingMaterials() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.BuildingMaterials)).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val linksRequest = HttpRequest(url = URL.BuildingMaterials, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val emptyResponse = authenticatedClient.get(request = linksRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = emptyResponse.status)
        assertTrue(actual = emptyResponse.body<List<BuildingMaterial>>().isEmpty())

        assertEquals(expected = HttpStatusCode.OK, actual = authenticatedClient.post(request = HttpRequest(url = URL.BuildingMaterials), body = FakeData.buildingMaterial).status)
        assertEquals(expected = listOf(element = FakeData.buildingMaterial), actual = authenticatedClient.get(request = linksRequest).body<List<BuildingMaterial>>().unstamped())
        assertEquals(expected = FakeData.buildingMaterial, actual = authenticatedClient.ktorGet(urlString = "${URL.BuildingMaterials.path}/${FakeData.buildingMaterial.uuid}").body<BuildingMaterial>().unstamped())
    }

    /** Verifies that reading building materials requires the building read permission, and writing them the building link permission together with the material read permission. */
    @Test
    fun permissions() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.BuildingMaterials)
        val materialReader = PermissionType.MATERIAL to PermissionType.MATERIAL.readOnly

        val cases = listOf(
            "materials" to mapOf(PermissionType.MATERIAL to PermissionType.MATERIAL.full) to (HttpStatusCode.Forbidden to HttpStatusCode.Forbidden),
            "building_reader" to mapOf(PermissionType.BUILDING to PermissionType.BUILDING.readOnly, materialReader) to (HttpStatusCode.OK to HttpStatusCode.Forbidden),
            "building_user_linker" to mapOf(PermissionType.BUILDING to PermissionType.BUILDING.full - PermissionAction.LINK, materialReader) to (HttpStatusCode.OK to HttpStatusCode.Forbidden),
            "building_linker" to mapOf(PermissionType.BUILDING to PermissionType.BUILDING.full) to (HttpStatusCode.OK to HttpStatusCode.Forbidden),
            "building_linker_and_material_reader" to mapOf(PermissionType.BUILDING to mapOf(PermissionAction.LINK to PermissionScope.ALL), materialReader) to (HttpStatusCode.Forbidden to HttpStatusCode.OK)
        )
        cases.forEach { [user, expected] ->
            val [username, permissions] = user
            val auth = seedUser(registrationForm = FakeData.registrationForm(username = username, permissions = permissions))
            val client = createClient(token = auth.bearer.accessToken)
            val actual = client.get(request = request).status to client.post(request = request, body = FakeData.buildingMaterial).status
            assertEquals(expected = expected, actual = actual, message = username)
        }
    }

    /** Verifies that a user granted the building read and link permissions on its own buildings only lists, gets and writes the building materials of the buildings it is linked to, and is refused the ones of any other building. */
    @Test
    fun buildingMaterialsOfOwnBuildings() = runServerTest {
        ServerFlags.set { it.copy(buildingUsers = true) }
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val permissions = mapOf(
            PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.LINK to PermissionScope.MINE),
            PermissionType.MATERIAL to PermissionType.MATERIAL.readOnly
        )
        val auth = seedUser(registrationForm = FakeData.registrationForm(username = "own_building_linker", permissions = permissions))
        val client = createClient(token = auth.bearer.accessToken)
        val request = HttpRequest(url = URL.BuildingMaterials)
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = adminClient.post(request = HttpRequest(url = URL.BuildingUsers), body = BuildingUser(buildingUuid = FakeData.building.uuid, userUuid = auth.user.uuid)).status
        )
        val otherBuildingLink = FakeData.buildingMaterial.copy(buildingUuid = uuid())
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = request, body = otherBuildingLink).status)

        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = FakeData.buildingMaterial).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = request, body = otherBuildingLink.copy(deletedAt = now())).status)

        assertEquals(expected = listOf(element = FakeData.buildingMaterial), actual = client.get(request = request).body<List<BuildingMaterial>>().unstamped())
        assertEquals(expected = HttpStatusCode.OK, actual = client.ktorGet(urlString = "${URL.BuildingMaterials.path}/${FakeData.buildingMaterial.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.BuildingMaterials.path}/${otherBuildingLink.uuid}").status)
    }

    /** Verifies that a database failure while listing building materials answers 500. */
    @Test
    fun getBuildingMaterialsDatabaseFailure() = runServerTest {
        installRouting()
        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        database.get().reset()

        assertEquals(expected = HttpStatusCode.InternalServerError, actual = authenticatedClient.get(request = HttpRequest(url = URL.BuildingMaterials)).status)
    }

    /** Verifies that fetching building materials with a watermark older than the tombstone retention is refused with 410, so the client runs a full sync. */
    @Test
    fun getBuildingMaterialsWithExpiredWatermarkIsGone() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes

        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.BuildingMaterials, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }

    /** Verifies that upserting a building material saves a silent notification for the users that can read building materials, carrying the device that made the change. */
    @Test
    fun upsertBuildingMaterialSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val deviceUuid = uuid()

        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.BuildingMaterials, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString())), body = FakeData.buildingMaterial).status)

        val notification = dependency.get().useCases.notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.BUILDING_MATERIAL).single()
        assertTrue(actual = notification.silent)
        assertEquals(expected = deviceUuid, actual = notification.authorDeviceUuid)
    }
}
