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

class BuildingUserTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(buildingUsers = true) }
    }

    /** Verifies that fetching building users requires authentication and returns the posted building users. */
    @Test
    fun getBuildingUsers() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.BuildingUsers)).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val linksRequest = HttpRequest(url = URL.BuildingUsers, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val emptyResponse = authenticatedClient.get(request = linksRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = emptyResponse.status)
        assertTrue(actual = emptyResponse.body<List<BuildingUser>>().isEmpty())

        assertEquals(expected = HttpStatusCode.OK, actual = authenticatedClient.post(request = HttpRequest(url = URL.BuildingUsers), body = FakeData.buildingUser).status)
        assertEquals(expected = listOf(element = FakeData.buildingUser), actual = authenticatedClient.get(request = linksRequest).body<List<BuildingUser>>().unstamped())
        assertEquals(expected = FakeData.buildingUser, actual = authenticatedClient.ktorGet(urlString = "${URL.BuildingUsers.path}/${FakeData.buildingUser.uuid}").body<BuildingUser>().unstamped())
    }

    /** Verifies that reading building users requires the building read permission and writing them the building link user permission, whatever the building link and user permissions are. */
    @Test
    fun permissions() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.BuildingUsers)

        val cases = listOf(
            "users" to mapOf(PermissionType.USER to PermissionType.USER.full) to (HttpStatusCode.Forbidden to HttpStatusCode.Forbidden),
            "building_reader" to mapOf(PermissionType.BUILDING to PermissionType.BUILDING.readOnly) to (HttpStatusCode.OK to HttpStatusCode.Forbidden),
            "building_linker" to mapOf(PermissionType.BUILDING to PermissionType.BUILDING.full - PermissionAction.LINK_USER, PermissionType.USER to PermissionType.USER.full) to (HttpStatusCode.OK to HttpStatusCode.Forbidden),
            "building_user_linker" to mapOf(PermissionType.BUILDING to mapOf(PermissionAction.LINK_USER to PermissionScope.ALL)) to (HttpStatusCode.Forbidden to HttpStatusCode.OK),
            "building_reader_and_user_linker" to mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.LINK_USER to PermissionScope.ALL)) to (HttpStatusCode.OK to HttpStatusCode.OK)
        )
        cases.forEach { [user, expected] ->
            val [username, permissions] = user
            val auth = seedUser(registrationForm = FakeData.registrationForm(username = username, permissions = permissions))
            val client = createClient(token = auth.bearer.accessToken)
            val actual = client.get(request = request).status to client.post(request = request, body = FakeData.buildingUser).status
            assertEquals(expected = expected, actual = actual, message = username)
        }
    }

    /** Verifies that a user reading only its own buildings gets the building users of the buildings it is linked to and its own, and is refused the building user of any other building. */
    @Test
    fun getBuildingUsersOfOwnBuildings() = runServerTest {
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val auth = seedUser(registrationForm = FakeData.registrationForm(username = "own_building_reader", permissions = mapOf(PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE))))
        val client = createClient(token = auth.bearer.accessToken)
        val request = HttpRequest(url = URL.BuildingUsers)

        val ownLink = BuildingUser(buildingUuid = FakeData.building.uuid, userUuid = auth.user.uuid)
        val sameBuildingLink = FakeData.buildingUser
        val otherBuildingLink = BuildingUser(buildingUuid = uuid(), userUuid = FakeData.user.uuid)
        listOf(ownLink, sameBuildingLink, otherBuildingLink).forEach {
            assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = request, body = it).status)
        }

        assertEquals(expected = setOf(ownLink, sameBuildingLink), actual = client.get(request = request).body<List<BuildingUser>>().unstamped().toSet())
        assertEquals(expected = HttpStatusCode.OK, actual = client.ktorGet(urlString = "${URL.BuildingUsers.path}/${sameBuildingLink.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.BuildingUsers.path}/${otherBuildingLink.uuid}").status)
        assertEquals(expected = 3, actual = adminClient.get(request = request).body<List<BuildingUser>>().size)
    }

    /** Verifies that linking a user to a building delivers the building and its stored links again to a sync that already ran. */
    @Test
    fun upsertBuildingUserDeliversTheBuildingAgain() = runServerTest {
        ServerFlags.set { it.copy(buildings = true, buildingEquipments = true) }
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Buildings), body = FakeData.building).status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.BuildingEquipments), body = FakeData.buildingEquipment).status)
        it.scheduler.advanceTimeBy(delayTime = 1.seconds)
        val sinceSync = mapOf<Query, String>(Query.LastSyncUtc to now().toString())
        assertTrue(actual = client.get(request = HttpRequest(url = URL.Buildings, queryMap = sinceSync)).body<List<Building>>().isEmpty())

        val deleted = FakeData.buildingUser.copy(deletedAt = now())
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.BuildingUsers), body = deleted).status)
        assertTrue(actual = client.get(request = HttpRequest(url = URL.Buildings, queryMap = sinceSync)).body<List<Building>>().isEmpty())

        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.BuildingUsers), body = FakeData.buildingUser.copy(modifiedAt = now())).status)
        assertEquals(expected = listOf(element = FakeData.building), actual = client.get(request = HttpRequest(url = URL.Buildings, queryMap = sinceSync)).body<List<Building>>().unstamped())
        assertEquals(expected = listOf(element = FakeData.buildingEquipment), actual = client.get(request = HttpRequest(url = URL.BuildingEquipments, queryMap = sinceSync)).body<List<BuildingEquipment>>().unstamped())
    }

    /** Verifies that a database failure while listing building users answers 500. */
    @Test
    fun getBuildingUsersDatabaseFailure() = runServerTest {
        installRouting()
        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        database.get().reset()

        assertEquals(expected = HttpStatusCode.InternalServerError, actual = authenticatedClient.get(request = HttpRequest(url = URL.BuildingUsers)).status)
    }

    /** Verifies that fetching building users with a watermark older than the tombstone retention is refused with 410, so the client runs a full sync. */
    @Test
    fun getBuildingUsersWithExpiredWatermarkIsGone() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes

        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.BuildingUsers, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }

    /** Verifies that upserting a building user saves a silent notification for the users that can read building users, carrying the device that made the change. */
    @Test
    fun upsertBuildingUserSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val deviceUuid = uuid()

        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.BuildingUsers, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString())), body = FakeData.buildingUser).status)

        val notification = dependency.get().useCases.notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.BUILDING_USER).single()
        assertTrue(actual = notification.silent)
        assertEquals(expected = deviceUuid, actual = notification.authorDeviceUuid)
    }
}
