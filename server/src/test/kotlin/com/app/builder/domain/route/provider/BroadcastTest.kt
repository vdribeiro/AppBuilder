package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeout
import io.ktor.http.HttpStatusCode
import com.app.builder.core.config.ServerFlags
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.URL
import com.app.builder.data.http.post
import com.app.builder.data.http.sse
import com.app.builder.domain.DeviceToken
import com.app.builder.domain.PushPayload
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class BroadcastTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(broadcastStream = true, broadcastFirebase = true) }
    }

    /** Verifies that broadcasting requires authentication and a valid payload, and reaches connected SSE clients. */
    @Test
    fun broadcast() = runServerTest {
        installRouting()

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.Broadcast), body = PushPayload.Flags()).status)

        val authenticatedClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(
            expected = HttpStatusCode.BadRequest,
            actual = authenticatedClient.post(
                request = HttpRequest(url = URL.Broadcast),
                body = "invalid"
            ).status
        )
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = authenticatedClient.post(
                request = HttpRequest(url = URL.Broadcast),
                body = PushPayload.Flags() as PushPayload
            ).status
        )

        var sseEventReceived = false
        client.sse(
            request = HttpRequest(url = URL.Broadcast),
            onConnected = {
                launch {
                    authenticatedClient.post(
                        request = HttpRequest(url = URL.Broadcast),
                        body = PushPayload.Flags() as PushPayload
                    )
                }
            }
        ) {
            sseEventReceived = true
            cancel()
        }
        assertTrue(actual = sseEventReceived)
    }

    /** Verifies that an open broadcast stream ends when the broadcast stream flag turns off. */
    @Test
    fun disabledFlagClosesTheStream() = runServerTest {
        installRouting()
        val client = createClient(token = null)

        withTimeout(timeMillis = 5_000L) {
            client.sse(
                request = HttpRequest(url = URL.Broadcast),
                onConnected = { ServerFlags.set { it.copy(broadcastStream = false) } }
            ) {}
        }
    }

    /** Verifies that, while only the broadcast Firebase flag is on, the subscribe and publish routes still answer. */
    @Test
    fun disabledStreamFlagKeepsTheOtherRoutes() = runServerTest {
        ServerFlags.set { it.copy(broadcastStream = false) }
        installRouting()

        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.BroadcastSubscribe), body = DeviceToken(deviceUuid = null, token = "fcmToken")).status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Broadcast), body = PushPayload.Flags() as PushPayload).status)
    }

    /** Verifies that, while only the broadcast stream flag is on, the subscribe route is not found and the publish route still answers. */
    @Test
    fun disabledFirebaseFlagKeepsTheOtherRoutes() = runServerTest {
        ServerFlags.set { it.copy(broadcastFirebase = false) }
        installRouting()

        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.post(request = HttpRequest(url = URL.BroadcastSubscribe), body = DeviceToken(deviceUuid = null, token = "fcmToken")).status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = HttpRequest(url = URL.Broadcast), body = PushPayload.Flags() as PushPayload).status)
    }

    /** Verifies that subscribing a device token to the broadcast topic succeeds without authentication and rejects an invalid body. */
    @Test
    fun broadcastSubscribe() = runServerTest {
        installRouting()
        val client = createClient(token = null)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = HttpRequest(url = URL.BroadcastSubscribe), body = "invalid body").status)

        val response = client.post(request = HttpRequest(url = URL.BroadcastSubscribe), body = DeviceToken(deviceUuid = null, token = "fcmToken"))
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
    }

    /** Verifies that publishing a broadcast is forbidden for a user without notification write permission. */
    @Test
    fun broadcastRequiresWritePermission() = runServerTest {
        installRouting()

        // FakeData.user has no permission at all for the notification entity type.
        val client = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = HttpRequest(url = URL.Broadcast), body = PushPayload.Flags() as PushPayload).status)
    }
}
