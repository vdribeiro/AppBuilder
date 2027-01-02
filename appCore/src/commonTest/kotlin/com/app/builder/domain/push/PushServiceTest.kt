package com.app.builder.domain.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.flow.updateAndGet
import kotlinx.coroutines.withContext
import io.ktor.client.engine.mock.toByteArray
import io.ktor.http.HttpStatusCode
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.platform.platform
import com.app.builder.data.device.getDeviceUuid
import com.app.builder.data.http.HttpClientFactory
import com.app.builder.data.http.Query
import com.app.builder.data.http.TestEngine
import com.app.builder.data.http.URL
import com.app.builder.data.http.notFound
import com.app.builder.data.http.respondMock
import com.app.builder.data.http.respondWebSocket
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.devicetoken.DeviceToken
import com.app.builder.domain.user.User
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class PushServiceTest: TestCase() {

    /** The ticket fixture handed out by the mock server. */
    private val ticketUuid = Uuid.random()

    /** Number of ticket requests received by the mock server. */
    private val ticketRequests = MutableStateFlow(value = 0)

    /** Number of push stream connections received by the mock server. */
    private val pushConnections = MutableStateFlow(value = 0)

    /** The ticket UUID query parameter of every push stream connection, in order. */
    private val connectedTickets = mutableListOf<String?>()

    /** The device UUID query parameter of every push stream connection, in order. */
    private val connectedDevices = mutableListOf<String?>()

    /** Number of device token registrations received by the mock server, failed ones included. */
    private val tokenRequests = MutableStateFlow(value = 0)

    /** The device token bodies received by the mock server, in order. */
    private val registeredTokens = MutableStateFlow(value = emptyList<DeviceToken>())

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(pushSocket = true, pushFirebase = true, http = true) }
    }

    /**
     * Builds a [PushService] backed by a mock server that hands out [ticketUuid] and streams [FakeData.notification] on every push connection.
     *
     * @param user The user the service listens for.
     * @param ticketStatus The status the ticket endpoint answers with.
     * @param sessionActive Whether the user's session can authenticate with the server.
     * @param failedTokenRequests How many device token registrations the server refuses before accepting them.
     * @param failedTokenStatus The status the server refuses those registrations with.
     * @return The fixture [PushService] instance.
     */
    private fun pushService(
        user: User,
        ticketStatus: HttpStatusCode = HttpStatusCode.OK,
        sessionActive: Flow<Boolean> = flowOf(value = true),
        failedTokenRequests: Int = 0,
        failedTokenStatus: HttpStatusCode = HttpStatusCode.InternalServerError
    ): PushService = PushManager(
        userUuid = user.uuid,
        sessionActive = sessionActive,
        httpClient = HttpClientFactory(engine = TestEngine { request ->
            when (request.url.encodedPath) {
                URL.Tickets.path -> {
                    ticketRequests.update { it + 1 }
                    respondMock(status = ticketStatus, content = encode(value = ticketUuid))
                }

                URL.Push.path -> {
                    connectedTickets.add(element = request.url.parameters[Query.TicketUuid.parameter])
                    connectedDevices.add(element = request.url.parameters[Query.DeviceUuid.parameter])
                    pushConnections.update { it + 1 }
                    respondWebSocket(pushPayload = FakeData.notification)
                }

                URL.DeviceTokens.path -> {
                    if (tokenRequests.updateAndGet { it + 1 } <= failedTokenRequests) return@TestEngine respondMock(status = failedTokenStatus)
                    val token = decode<DeviceToken>(value = request.body.toByteArray().decodeToString())
                    if (token != null) registeredTokens.update { it + token }
                    respondMock()
                }

                else -> notFound(request = request)
            }
        }).httpClient
    )

    /** Verifies that a payload addressed to the current user is handled and delivered through [PushProvider.pushPayloads]. */
    @Test
    fun payloadForCurrentUserIsDelivered() = runUnitTest {
        val pushService = pushService(user = FakeData.adminUser)

        pushService.start()
        val delivered = PushProvider.pushPayloads.first()
        pushService.stop()

        assertEquals(expected = FakeData.notification, actual = delivered)
    }

    /** Verifies that the push stream is opened with the requested ticket and this device's UUID. */
    @Test
    fun pushStreamUsesTheRequestedTicketAndDeviceUuid() = runUnitTest {
        val pushService = pushService(user = FakeData.adminUser)

        pushService.start()
        pushConnections.first { it > 0 }
        pushService.stop()

        assertEquals(expected = ticketUuid.toString(), actual = connectedTickets.first())
        assertEquals(expected = getDeviceUuid().toString(), actual = connectedDevices.first())
    }

    /** Verifies that a payload addressed to a different user is dropped instead of being handled. */
    @Test
    fun payloadForDifferentUserIsDropped() = runUnitTest {
        val pushService = pushService(user = FakeData.user)

        pushService.start()
        // A second ticket request is only made once the first stream, including its payload, has been fully processed
        ticketRequests.first { it > 1 }
        pushService.stop()

        assertTrue(actual = PushProvider.handlePushPayload(pushPayload = FakeData.notification), message = "the payload was already handled")
    }

    /** Verifies that a failed ticket request is retried without opening the push stream. */
    @Test
    fun failedTicketRequestIsRetriedWithoutConnecting() = runUnitTest {
        val pushService = pushService(user = FakeData.adminUser, ticketStatus = HttpStatusCode.InternalServerError)

        pushService.start()
        ticketRequests.first { it > 1 }
        pushService.stop()

        assertEquals(expected = 0, actual = pushConnections.value)
    }

    /** Verifies that no ticket is requested while the user's session is inactive, and that the stream connects once it becomes active. */
    @Test
    fun waitsForAnActiveSession() = runUnitTest {
        val sessionActive = MutableStateFlow(value = false)
        val pushService = pushService(user = FakeData.adminUser, sessionActive = sessionActive)

        pushService.start()
        withContext(context = Dispatcher.IO) { delay(timeMillis = 500) }
        assertEquals(expected = 0, actual = ticketRequests.value)

        sessionActive.value = true
        pushConnections.first { it > 0 }
        pushService.stop()
    }

    /** Verifies that a push token set on [PushProvider] is registered with the server alongside this device's UUID. */
    @Test
    fun pushTokenIsRegisteredWithTheDeviceUuid() = runUnitTest {
        val pushService = pushService(user = FakeData.adminUser)

        pushService.start()
        PushProvider.setToken(token = "token")
        val registered = registeredTokens.first { it.isNotEmpty() }
        pushService.stop()

        assertEquals(expected = listOf(DeviceToken(deviceUuid = getDeviceUuid(), token = "token", os = platform.os)), actual = registered)
    }

    /** Verifies that starting an already running service is a no-op, so the push token is registered only once. */
    @Test
    fun startingTwiceKeepsASingleTokenRegistration() = runUnitTest {
        val pushService = pushService(user = FakeData.adminUser)

        pushService.start()
        pushService.start()
        PushProvider.setToken(token = "token")
        registeredTokens.first { it.isNotEmpty() }
        testScheduler.runCurrent()
        pushService.stop()

        assertEquals(expected = 1, actual = registeredTokens.value.size)
    }

    /** Verifies that a stopped service can be started again, registering the push token anew. */
    @Test
    fun restartingAfterStopRegistersTheTokenAgain() = runUnitTest {
        val pushService = pushService(user = FakeData.adminUser)
        PushProvider.setToken(token = "token")
        pushService.start()
        registeredTokens.first { it.size == 1 }
        pushService.stop()

        pushService.start()
        registeredTokens.first { it.size == 2 }
        pushService.stop()
    }

    /** Verifies that the push token is registered again once a session ends and a new one starts, so a user logging in after another on the same device receives pushes. */
    @Test
    fun newSessionRegistersTheTokenAgain() = runUnitTest {
        val sessionActive = MutableStateFlow(value = true)
        val pushService = pushService(user = FakeData.adminUser, sessionActive = sessionActive)
        PushProvider.setToken(token = "token")
        pushService.start()
        registeredTokens.first { it.size == 1 }

        sessionActive.value = false
        testScheduler.runCurrent()
        sessionActive.value = true
        registeredTokens.first { it.size == 2 }
        pushService.stop()
    }

    /** Verifies that a failing push token registration stops being retried once the session ends. */
    @Test
    fun endedSessionStopsRetryingTheTokenRegistration() = runUnitTest {
        val sessionActive = MutableStateFlow(value = true)
        val pushService = pushService(user = FakeData.adminUser, sessionActive = sessionActive, failedTokenRequests = Int.MAX_VALUE)
        PushProvider.setToken(token = "token")
        pushService.start()
        tokenRequests.first { it > 0 }

        sessionActive.value = false
        testScheduler.runCurrent()
        val requests = tokenRequests.value
        testScheduler.advanceTimeBy(delayTime = 10.minutes)
        pushService.stop()

        assertEquals(expected = requests, actual = tokenRequests.value)
    }

    /** Verifies that a refused push token registration is retried until the server accepts it. */
    @Test
    fun failedTokenRegistrationIsRetried() = runUnitTest {
        val pushService = pushService(user = FakeData.adminUser, failedTokenRequests = 2)
        PushProvider.setToken(token = "token")
        pushService.start()
        registeredTokens.first { it.isNotEmpty() }
        pushService.stop()

        assertEquals(expected = 3, actual = tokenRequests.value)
        assertEquals(expected = 1, actual = registeredTokens.value.size)
    }

    /** Verifies that a push token registration the server refuses for good, here as a bad request, is not retried. */
    @Test
    fun refusedTokenRegistrationIsNotRetried() = runUnitTest {
        val pushService = pushService(user = FakeData.adminUser, failedTokenRequests = 1, failedTokenStatus = HttpStatusCode.BadRequest)
        PushProvider.setToken(token = "token")
        pushService.start()
        tokenRequests.first { it > 0 }
        testScheduler.advanceTimeBy(delayTime = 10.minutes)
        pushService.stop()

        assertEquals(expected = 1, actual = tokenRequests.value)
        assertTrue(actual = registeredTokens.value.isEmpty())
    }

    /** Verifies that a running service connects when the push socket and push Firebase feature flags turn on and stops reconnecting when they turn off. */
    @Test
    fun runningServiceFollowsThePushFlag() = runUnitTest {
        ClientFlags.set { it.copy(pushSocket = false, pushFirebase = false) }
        val pushService = pushService(user = FakeData.adminUser)
        pushService.start()
        testScheduler.runCurrent()
        assertEquals(expected = 0, actual = ticketRequests.value)

        ClientFlags.set { it.copy(pushSocket = true, pushFirebase = true) }
        pushConnections.first { it > 0 }

        ClientFlags.set { it.copy(pushSocket = false, pushFirebase = false) }
        testScheduler.runCurrent()
        val requests = ticketRequests.value
        testScheduler.advanceTimeBy(delayTime = 10.minutes)
        pushService.stop()

        assertEquals(expected = requests, actual = ticketRequests.value)
    }

    /** Verifies that, while the push socket feature flag is off, a running service registers the push token without requesting a ticket, and connects once the flag turns on. */
    @Test
    fun runningServiceFollowsThePushSocketFlag() = runUnitTest {
        ClientFlags.set { it.copy(pushSocket = false) }
        val pushService = pushService(user = FakeData.adminUser)
        pushService.start()
        PushProvider.setToken(token = "token")
        registeredTokens.first { it.isNotEmpty() }
        testScheduler.runCurrent()
        assertEquals(expected = 0, actual = ticketRequests.value)

        ClientFlags.set { it.copy(pushSocket = true) }
        pushConnections.first { it > 0 }

        ClientFlags.set { it.copy(pushSocket = false) }
        testScheduler.runCurrent()
        val requests = ticketRequests.value
        testScheduler.advanceTimeBy(delayTime = 10.minutes)
        pushService.stop()

        assertEquals(expected = requests, actual = ticketRequests.value)
    }

    /** Verifies that, while the push Firebase feature flag is off, a running service connects without registering the push token, and registers it once the flag turns on. */
    @Test
    fun runningServiceFollowsThePushFirebaseFlag() = runUnitTest {
        ClientFlags.set { it.copy(pushFirebase = false) }
        val pushService = pushService(user = FakeData.adminUser)
        pushService.start()
        PushProvider.setToken(token = "token")
        pushConnections.first { it > 0 }
        testScheduler.runCurrent()
        assertTrue(actual = registeredTokens.value.isEmpty())

        ClientFlags.set { it.copy(pushFirebase = true) }
        registeredTokens.first { it.isNotEmpty() }
        pushService.stop()
    }

    /** Verifies that starting the service does nothing while the push socket and push Firebase feature flags are disabled. */
    @Test
    fun startIsIgnoredWhilePushIsDisabled() = runUnitTest {
        ClientFlags.set { it.copy(pushSocket = false, pushFirebase = false) }
        val pushService = pushService(user = FakeData.adminUser)

        pushService.start()
        PushProvider.setToken(token = "token")
        testScheduler.runCurrent()
        pushService.stop()

        assertEquals(expected = 0, actual = ticketRequests.value)
        assertTrue(actual = registeredTokens.value.isEmpty())
        assertTrue(actual = PushProvider.handlePushPayload(pushPayload = FakeData.notification), message = "the payload was already handled")
    }
}
