package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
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
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.Permissions
import com.app.builder.domain.usecase.notification.getEntityNotifications
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet

class DeviceLocationTest: TestCase() {

    /** A device location of the admin user. */
    private val adminDeviceLocation = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)

    /** The permissions of a user that reads and creates its own device locations only. */
    private val ownPermissions: Permissions = mapOf(PermissionType.DEVICE_LOCATION to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.MINE))

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(deviceLocations = true) }
    }

    /** Verifies that fetching device locations requires authentication and reflects previously posted device locations. */
    @Test
    fun getDeviceLocations() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.DeviceLocations)).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val deviceLocationsRequest = HttpRequest(url = URL.DeviceLocations, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val emptyResponse = authenticatedClient.get(request = deviceLocationsRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = emptyResponse.status)
        assertTrue(actual = emptyResponse.body<List<DeviceLocation>>().isEmpty())

        authenticatedClient.post(request = HttpRequest(url = URL.DeviceLocations), body = adminDeviceLocation)
        val listResponse = authenticatedClient.get(request = deviceLocationsRequest)
        assertEquals(expected = HttpStatusCode.OK, actual = listResponse.status)
        assertEquals(expected = listOf(adminDeviceLocation), actual = listResponse.body<List<DeviceLocation>>().unstamped())
    }

    /** Verifies that reporting a device location requires authentication, rejects invalid bodies and out-of-range coordinates, and returns the saved fix otherwise. */
    @Test
    fun upsertDeviceLocation() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.DeviceLocations), body = adminDeviceLocation).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        val request = HttpRequest(url = URL.DeviceLocations)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = authenticatedClient.post(request = request, body = "invalid body").status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = authenticatedClient.post(request = request, body = adminDeviceLocation.copy(uuid = uuid(), latitude = 200.0)).status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = authenticatedClient.post(request = request, body = adminDeviceLocation.copy(uuid = uuid(), longitude = -200.0)).status)

        val response = authenticatedClient.post(request = request, body = adminDeviceLocation)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = listOf(adminDeviceLocation), actual = listOf(response.body<DeviceLocation>().unstamped()))
    }

    /** Verifies fetching a single device location by UUID: returns the device location, 404s when missing, and 400s on a malformed UUID. */
    @Test
    fun getDeviceLocation() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.ktorGet(urlString = "${URL.DeviceLocations.path}/not-a-uuid").status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.ktorGet(urlString = "${URL.DeviceLocations.path}/${uuid()}").status)

        client.post(request = HttpRequest(url = URL.DeviceLocations), body = adminDeviceLocation)
        val response = client.ktorGet(urlString = "${URL.DeviceLocations.path}/${adminDeviceLocation.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = listOf(adminDeviceLocation), actual = listOf(response.body<DeviceLocation>().unstamped()))
    }

    /** Verifies that fetching device locations paginates using the modifiedAt/UUID cursor. */
    @Test
    fun getDeviceLocationsPaginated() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)

        val first = adminDeviceLocation.copy(uuid = uuid(), modifiedAt = now())
        val second = adminDeviceLocation.copy(uuid = uuid(), modifiedAt = now() + 1.seconds)
        client.post(request = HttpRequest(url = URL.DeviceLocations), body = first)
        client.post(request = HttpRequest(url = URL.DeviceLocations), body = second)

        val firstPageRequest = HttpRequest(url = URL.DeviceLocations, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z", Query.PageSize to "1"))
        val firstPageResponse = client.get(request = firstPageRequest).body<List<DeviceLocation>>()
        assertEquals(expected = listOf(second), actual = firstPageResponse.unstamped())

        val secondPageRequest = HttpRequest(
            url = URL.DeviceLocations,
            queryMap = mapOf(
                Query.LastSyncUtc to "1970-01-01T00:00:00Z",
                Query.PageSize to "1",
                Query.CursorUtc to firstPageResponse.last().receivedAt.toString(),
                Query.CursorUuid to firstPageResponse.last().uuid.toString()
            )
        )
        assertEquals(expected = listOf(first), actual = client.get(request = secondPageRequest).body<List<DeviceLocation>>().unstamped())
    }

    /** Verifies that a user granted the device location permissions on its own rows only creates its own device location and reads it back, alone, from the list and by UUID, and that a user granted none is refused every device location route. */
    @Test
    fun userReadingItsOwnDeviceLocationsReachesOnlyThose() = runServerTest {
        installRouting()

        val adminClient = createClient(token = adminBearerToken.accessToken)
        adminClient.post(request = HttpRequest(url = URL.DeviceLocations), body = adminDeviceLocation)

        val ownAuth = seedUser(registrationForm = FakeData.registrationForm(username = "own_device_location_user", permissions = ownPermissions))
        val ownClient = createClient(token = ownAuth.bearer.accessToken)
        val ownDeviceLocation = FakeData.deviceLocation.copy(userUuid = ownAuth.user.uuid)
        assertEquals(expected = HttpStatusCode.OK, actual = ownClient.post(request = HttpRequest(url = URL.DeviceLocations), body = ownDeviceLocation).status)

        assertEquals(expected = listOf(ownDeviceLocation), actual = ownClient.get(request = HttpRequest(url = URL.DeviceLocations)).body<List<DeviceLocation>>().unstamped())
        assertEquals(expected = HttpStatusCode.OK, actual = ownClient.ktorGet(urlString = "${URL.DeviceLocations.path}/${ownDeviceLocation.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = ownClient.ktorGet(urlString = "${URL.DeviceLocations.path}/${adminDeviceLocation.uuid}").status)

        assertEquals(expected = 2, actual = adminClient.get(request = HttpRequest(url = URL.DeviceLocations)).body<List<DeviceLocation>>().size)

        // FakeData.account has no device location permission.
        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.get(request = HttpRequest(url = URL.DeviceLocations)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.ktorGet(urlString = "${URL.DeviceLocations.path}/${ownDeviceLocation.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = HttpRequest(url = URL.DeviceLocations), body = FakeData.deviceLocation.copy(uuid = uuid())).status)
    }

    /** Verifies that a user granted only the creation of its own device locations can create one and send it again unchanged, but can't change it, delete it or create one for another user. */
    @Test
    fun userCreatingItsOwnDeviceLocationsOnlyCreatesThose() = runServerTest {
        installRouting()

        val ownAuth = seedUser(registrationForm = FakeData.registrationForm(username = "own_device_location_user", permissions = ownPermissions))
        val ownClient = createClient(token = ownAuth.bearer.accessToken)
        val ownDeviceLocation = FakeData.deviceLocation.copy(userUuid = ownAuth.user.uuid)
        val request = HttpRequest(url = URL.DeviceLocations)
        assertEquals(expected = HttpStatusCode.OK, actual = ownClient.post(request = request, body = ownDeviceLocation).status)
        assertEquals(expected = HttpStatusCode.OK, actual = ownClient.post(request = request, body = ownDeviceLocation).status)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = ownClient.post(request = request, body = ownDeviceLocation.copy(latitude = 0.0)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = ownClient.post(request = request, body = ownDeviceLocation.copy(deletedAt = now())).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = ownClient.post(request = request, body = adminDeviceLocation).status)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        val stored = adminClient.ktorGet(urlString = "${URL.DeviceLocations.path}/${ownDeviceLocation.uuid}").body<DeviceLocation>()
        assertEquals(expected = listOf(ownDeviceLocation), actual = listOf(stored.unstamped()))
    }

    /** Verifies that a user granted the deletion of its own device locations deletes its own, but not the device location of another user. */
    @Test
    fun userDeletingItsOwnDeviceLocationsOnlyDeletesThose() = runServerTest {
        installRouting()

        val adminClient = createClient(token = adminBearerToken.accessToken)
        val request = HttpRequest(url = URL.DeviceLocations)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = request, body = adminDeviceLocation).status)

        val ownAuth = seedUser(registrationForm = FakeData.registrationForm(
            username = "own_device_location_deleter",
            permissions = mapOf(PermissionType.DEVICE_LOCATION to PermissionType.DEVICE_LOCATION.actions.keys.associateWith { PermissionScope.MINE })
        ))
        val ownClient = createClient(token = ownAuth.bearer.accessToken)
        val ownDeviceLocation = FakeData.deviceLocation.copy(userUuid = ownAuth.user.uuid)
        assertEquals(expected = HttpStatusCode.OK, actual = ownClient.post(request = request, body = ownDeviceLocation).status)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = ownClient.post(request = request, body = adminDeviceLocation.copy(deletedAt = now())).status)
        assertEquals(expected = HttpStatusCode.OK, actual = ownClient.post(request = request, body = ownDeviceLocation.copy(deletedAt = now())).status)
    }

    /** Verifies that a user granted only the reading of every device location reads the device locations of every user, but creates none. */
    @Test
    fun userWithReadPermissionReadsEveryDeviceLocation() = runServerTest {
        installRouting()

        val adminClient = createClient(token = adminBearerToken.accessToken)
        adminClient.post(request = HttpRequest(url = URL.DeviceLocations), body = adminDeviceLocation)

        val readerAuth = seedUser(registrationForm = FakeData.registrationForm(username = "device_location_reader", permissions = mapOf(PermissionType.DEVICE_LOCATION to PermissionType.DEVICE_LOCATION.readOnly)))
        val readerClient = createClient(token = readerAuth.bearer.accessToken)

        assertEquals(expected = listOf(adminDeviceLocation), actual = readerClient.get(request = HttpRequest(url = URL.DeviceLocations)).body<List<DeviceLocation>>().unstamped())
        assertEquals(expected = HttpStatusCode.OK, actual = readerClient.ktorGet(urlString = "${URL.DeviceLocations.path}/${adminDeviceLocation.uuid}").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = readerClient.post(request = HttpRequest(url = URL.DeviceLocations), body = adminDeviceLocation.copy(latitude = 0.0)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = readerClient.post(request = HttpRequest(url = URL.DeviceLocations), body = adminDeviceLocation.copy(uuid = uuid(), userUuid = readerAuth.user.uuid)).status)
    }

    /** Verifies that a user granted every device location action deletes the device location of another user, but can't change it or create one for another user. */
    @Test
    fun userWithEveryPermissionOnlyDeletesTheDeviceLocationsOfOthers() = runServerTest {
        installRouting()

        val ownAuth = seedUser(registrationForm = FakeData.registrationForm(username = "own_device_location_user", permissions = ownPermissions))
        val deviceLocation = FakeData.deviceLocation.copy(userUuid = ownAuth.user.uuid)
        val request = HttpRequest(url = URL.DeviceLocations)
        assertEquals(expected = HttpStatusCode.OK, actual = createClient(token = ownAuth.bearer.accessToken).post(request = request, body = deviceLocation).status)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = adminClient.post(request = request, body = deviceLocation.copy(latitude = 0.0)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = adminClient.post(request = request, body = deviceLocation.copy(uuid = uuid())).status)
        val stored = adminClient.ktorGet(urlString = "${URL.DeviceLocations.path}/${deviceLocation.uuid}").body<DeviceLocation>()
        assertEquals(expected = listOf(deviceLocation), actual = listOf(stored.unstamped()))

        val deletedDeviceLocation = deviceLocation.copy(deletedAt = now())
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = request, body = deletedDeviceLocation).status)
        val deleted = adminClient.ktorGet(urlString = "${URL.DeviceLocations.path}/${deviceLocation.uuid}").body<DeviceLocation>()
        assertEquals(expected = deletedDeviceLocation.deletedAt?.toEpochMilliseconds(), actual = deleted.deletedAt?.toEpochMilliseconds())
    }

    /** Verifies that a database failure while listing device locations answers 500 rather than an empty list, so a client never takes it as having nothing new to sync. */
    @Test
    fun getDeviceLocationsDatabaseFailure() = runServerTest {
        installRouting()
        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        database.get().reset()

        assertEquals(expected = HttpStatusCode.InternalServerError, actual = authenticatedClient.get(request = HttpRequest(url = URL.DeviceLocations)).status)
    }

    /** Verifies that fetching device locations with a watermark older than the tombstone retention is refused with 410, so the client runs a full sync. */
    @Test
    fun getDeviceLocationsWithExpiredWatermarkIsGone() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes

        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.DeviceLocations, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }

    /** Verifies that upserting a device location of the own user saves a silent notification for its owner, carrying the device that made the change, and for the users that read every device location, but for no other user. */
    @Test
    fun upsertDeviceLocationSavesANotification() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val deviceUuid = uuid()
        val notificationsUseCases = dependency.get().useCases.notificationsUseCases
        val other = seedUser(registrationForm = FakeData.registrationForm(username = "other_device_location_user", permissions = mapOf(PermissionType.USER to PermissionType.USER.readOnly)))

        val ownAuth = seedUser(registrationForm = FakeData.registrationForm(username = "own_device_location_user", permissions = ownPermissions))
        val ownClient = createClient(token = ownAuth.bearer.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = ownClient.post(request = HttpRequest(url = URL.DeviceLocations, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString())), body = FakeData.deviceLocation.copy(userUuid = ownAuth.user.uuid)).status)

        val owner = notificationsUseCases.getEntityNotifications(userUuid = ownAuth.user.uuid, entityType = EntityType.DEVICE_LOCATION).single()
        assertTrue(actual = owner.silent)
        assertEquals(expected = deviceUuid, actual = owner.authorDeviceUuid)
        val reader = notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.DEVICE_LOCATION).single()
        assertTrue(actual = reader.silent)
        assertNull(actual = reader.authorDeviceUuid)
        assertTrue(actual = notificationsUseCases.getEntityNotifications(userUuid = other.user.uuid, entityType = EntityType.DEVICE_LOCATION).isEmpty())
    }
}
