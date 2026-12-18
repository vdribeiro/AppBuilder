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

class EquipmentUserTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(equipmentUsers = true) }
    }

    /** Verifies that fetching equipment users requires authentication and returns the posted equipment users. */
    @Test
    fun getEquipmentUsers() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.EquipmentUsers)).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val linksRequest = HttpRequest(url = URL.EquipmentUsers, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val emptyResponse = authenticatedClient.get(request = linksRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = emptyResponse.status)
        assertTrue(actual = emptyResponse.body<List<EquipmentUser>>().isEmpty())

        assertEquals(expected = HttpStatusCode.OK, actual = authenticatedClient.post(request = HttpRequest(url = URL.EquipmentUsers), body = FakeData.equipmentUser).status)
        assertEquals(expected = listOf(element = FakeData.equipmentUser), actual = authenticatedClient.get(request = linksRequest).body<List<EquipmentUser>>().unstamped())
        assertEquals(expected = FakeData.equipmentUser, actual = authenticatedClient.ktorGet(urlString = "${URL.EquipmentUsers.path}/${FakeData.equipmentUser.uuid}").body<EquipmentUser>().unstamped())
    }

    /** Verifies that reading equipment users requires the equipment read permission and writing them the equipment link user permission, whatever the other equipment and user permissions are. */
    @Test
    fun permissions() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.EquipmentUsers)

        val cases = listOf(
            "users" to mapOf(PermissionType.USER to PermissionType.USER.full) to (HttpStatusCode.Forbidden to HttpStatusCode.Forbidden),
            "equipment_reader" to mapOf(PermissionType.EQUIPMENT to PermissionType.EQUIPMENT.readOnly) to (HttpStatusCode.OK to HttpStatusCode.Forbidden),
            "equipment_editor" to mapOf(PermissionType.EQUIPMENT to PermissionType.EQUIPMENT.full - PermissionAction.LINK_USER, PermissionType.USER to PermissionType.USER.full) to (HttpStatusCode.OK to HttpStatusCode.Forbidden),
            "equipment_user_linker" to mapOf(PermissionType.EQUIPMENT to mapOf(PermissionAction.LINK_USER to PermissionScope.ALL)) to (HttpStatusCode.Forbidden to HttpStatusCode.OK),
            "equipment_reader_and_user_linker" to mapOf(PermissionType.EQUIPMENT to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.LINK_USER to PermissionScope.ALL)) to (HttpStatusCode.OK to HttpStatusCode.OK)
        )
        cases.forEach { [user, expected] ->
            val [username, permissions] = user
            val auth = seedUser(registrationForm = FakeData.registrationForm(username = username, permissions = permissions))
            val client = createClient(token = auth.bearer.accessToken)
            val actual = client.get(request = request).status to client.post(request = request, body = FakeData.equipmentUser).status
            assertEquals(expected = expected, actual = actual, message = username)
        }
    }

    /** Verifies that a user reading only its own equipments gets the equipment users of the equipments it is linked to and its own, and is refused the equipment user of any other equipment. */
    @Test
    fun getEquipmentUsersOfOwnEquipments() = runServerTest {
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val auth = seedUser(registrationForm = FakeData.registrationForm(username = "own_equipment_reader", permissions = mapOf(PermissionType.EQUIPMENT to mapOf(PermissionAction.READ to PermissionScope.MINE))))
        val client = createClient(token = auth.bearer.accessToken)
        val request = HttpRequest(url = URL.EquipmentUsers)

        val ownLink = EquipmentUser(equipmentUuid = FakeData.equipment.uuid, userUuid = auth.user.uuid)
        val sameEquipmentLink = FakeData.equipmentUser
        val otherEquipmentLink = EquipmentUser(equipmentUuid = uuid(), userUuid = FakeData.user.uuid)
        listOf(ownLink, sameEquipmentLink, otherEquipmentLink).forEach {
            assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = request, body = it).status)
        }

        assertEquals(expected = setOf(ownLink, sameEquipmentLink), actual = client.get(request = request).body<List<EquipmentUser>>().unstamped().toSet())
        assertEquals(expected = HttpStatusCode.OK, actual = client.ktorGet(urlString = "${URL.EquipmentUsers.path}/${sameEquipmentLink.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.ktorGet(urlString = "${URL.EquipmentUsers.path}/${otherEquipmentLink.uuid}").status)
        assertEquals(expected = 3, actual = adminClient.get(request = request).body<List<EquipmentUser>>().size)
    }

    /** Verifies that linking a user to an equipment delivers the equipment again to a sync that already ran. */
    @Test
    fun upsertEquipmentUserDeliversTheEquipmentAgain() = runServerTest {
        ServerFlags.set { it.copy(equipments = true) }
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Equipments), body = FakeData.equipment).status)
        it.scheduler.advanceTimeBy(delayTime = 1.seconds)
        val sinceSync = mapOf<Query, String>(Query.LastSyncUtc to now().toString())
        assertTrue(actual = client.get(request = HttpRequest(url = URL.Equipments, queryMap = sinceSync)).body<List<Equipment>>().isEmpty())

        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.EquipmentUsers), body = FakeData.equipmentUser.copy(modifiedAt = now())).status)
        assertEquals(expected = listOf(element = FakeData.equipment), actual = client.get(request = HttpRequest(url = URL.Equipments, queryMap = sinceSync)).body<List<Equipment>>().unstamped())
    }

    /** Verifies that a database failure while listing equipment users answers 500. */
    @Test
    fun getEquipmentUsersDatabaseFailure() = runServerTest {
        installRouting()
        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        database.get().reset()

        assertEquals(expected = HttpStatusCode.InternalServerError, actual = authenticatedClient.get(request = HttpRequest(url = URL.EquipmentUsers)).status)
    }

    /** Verifies that fetching equipment users with a watermark older than the tombstone retention is refused with 410, so the client runs a full sync. */
    @Test
    fun getEquipmentUsersWithExpiredWatermarkIsGone() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes

        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.EquipmentUsers, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }

    /** Verifies that upserting an equipment user saves a silent notification for the users that can read equipment users, carrying the device that made the change. */
    @Test
    fun upsertEquipmentUserSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val deviceUuid = uuid()

        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.EquipmentUsers, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString())), body = FakeData.equipmentUser).status)

        val notification = dependency.get().useCases.notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.EQUIPMENT_USER).single()
        assertTrue(actual = notification.silent)
        assertEquals(expected = deviceUuid, actual = notification.authorDeviceUuid)
    }
}
