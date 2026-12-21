package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import io.ktor.client.call.body
import io.ktor.http.HttpStatusCode
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.http.Header
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.post
import com.app.builder.domain.EntityType
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.domain.usecase.notification.getEntityNotifications
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class NotificationPreferenceTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(pushSocket = true) }
    }

    /** Verifies that the notification preference routes require authentication, and that a saved preference is returned to its user alone. */
    @Test
    fun notificationPreferences() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.NotificationPreferences)
        val preference = NotificationPreference(entityType = EntityType.TASK, shown = true)

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = request).status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = request, body = preference).status)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = emptyList(), actual = adminClient.get(request = request).body<List<NotificationPreference>>())
        val response = adminClient.post(request = request, body = preference)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = preference, actual = response.body<NotificationPreference>())
        assertEquals(expected = listOf(preference), actual = adminClient.get(request = request).body<List<NotificationPreference>>())

        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = emptyList(), actual = userClient.get(request = request).body<List<NotificationPreference>>())
    }

    /** Verifies that saving a notification preference saves a silent notification for its user alone, carrying the device that made the change. */
    @Test
    fun saveNotificationPreferenceNotifiesItsUser() = runServerTest {
        installRouting()
        val deviceUuid = uuid()
        val request = HttpRequest(url = URL.NotificationPreferences, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString()))

        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.post(request = request, body = NotificationPreference(entityType = EntityType.TASK, shown = true)).status)

        val notificationsUseCases = dependency.get().useCases.notificationsUseCases
        val notification = notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.NOTIFICATION).single()
        assertTrue(actual = notification.silent)
        assertEquals(expected = deviceUuid, actual = notification.authorDeviceUuid)
        assertEquals(expected = emptyList(), actual = notificationsUseCases.getEntityNotifications(userUuid = FakeData.user.uuid, entityType = EntityType.NOTIFICATION))
    }
}
