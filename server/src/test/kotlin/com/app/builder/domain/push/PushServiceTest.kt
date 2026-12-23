package com.app.builder.domain.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withTimeout
import kotlinx.coroutines.withTimeoutOrNull
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.platform.OS
import com.app.builder.core.security.uuid
import com.app.builder.data.http.FakeWebSocketSession
import com.app.builder.domain.EntityType
import com.app.builder.domain.devicetoken.DeviceToken
import com.app.builder.domain.file.NoOpFileStorage
import com.app.builder.domain.usecase.Gateways
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.notification.Author
import com.app.builder.domain.usecase.notification.getAdminEntityNotifications
import com.app.builder.domain.usecase.notification.saveAdminEntityNotification
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData

class PushServiceTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(pushSocket = true, pushFirebase = true) }
    }

    /** Verifies that a connection can be added with a valid ticket and removed afterward. */
    @Test
    fun addConnection() = runServerTest {
        val pushService = dependency.get().pushService
        val deviceUuid = uuid()
        val session = FakeWebSocketSession()

        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)

        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = deviceUuid, session = session))
        assertNull(actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = deviceUuid, session = FakeWebSocketSession()))
        assertNull(actual = pushService.addConnection(ticketUuid = uuid(), deviceUuid = deviceUuid, session = FakeWebSocketSession()))
        assertTrue(actual = pushService.removeConnection(userUuid = FakeData.adminUser.uuid, deviceUuid = deviceUuid, session = session))
    }

    /** Verifies that removing a stale connection does not evict a newer connection for the same device. */
    @Test
    fun staleRemovalDoesNotEvictReplacementConnection() = runServerTest {
        val useCases = dependency.get().useCases
        val pushService = dependency.get().pushService
        val deviceUuid = uuid()
        val deadSession = FakeWebSocketSession()
        val liveSession = FakeWebSocketSession()

        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = deviceUuid, session = deadSession))

        val reconnectTicket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = reconnectTicket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = reconnectTicket, deviceUuid = deviceUuid, session = liveSession))

        assertFalse(actual = pushService.removeConnection(userUuid = FakeData.adminUser.uuid, deviceUuid = deviceUuid, session = deadSession))
        assertEquals(expected = listOf(deviceUuid), actual = useCases.connectionUseCases.getConnectedDeviceUuids(userUuid = FakeData.adminUser.uuid))

        assertTrue(actual = pushService.removeConnection(userUuid = FakeData.adminUser.uuid, deviceUuid = deviceUuid, session = liveSession))
        assertTrue(actual = useCases.connectionUseCases.getConnectedDeviceUuids(userUuid = FakeData.adminUser.uuid).isEmpty())
    }

    /** Verifies that connections are rejected once the global or per-user connection limits are reached. */
    @Test
    fun addConnectionWithLimits() = runServerTest {
        ServerConfigs.set { it.copy(pushMaxConnections = 0) }
        val pushService = dependency.get().pushService
        val deviceUuid = uuid()

        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)

        assertNull(actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = deviceUuid, session = FakeWebSocketSession()))

        ServerConfigs.set {
            it.copy(
                pushMaxConnections = 2,
                pushMaxUserConnections = 1
            )
        }

        val anotherTicket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = anotherTicket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = anotherTicket, deviceUuid = deviceUuid, session = FakeWebSocketSession()))

        val yetAnotherTicket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = yetAnotherTicket)
        assertNull(actual = pushService.addConnection(ticketUuid = yetAnotherTicket, deviceUuid = uuid(), session = FakeWebSocketSession()))

        val reconnectTicket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = reconnectTicket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = reconnectTicket, deviceUuid = deviceUuid, session = FakeWebSocketSession()))
    }

    /** Verifies that an expired ticket is rejected when adding a connection. */
    @Test
    fun expiredTicketIsRejected() = runServerTest {
        ServerConfigs.set { it.copy(ticketTtl = -1L) }
        val pushService = dependency.get().pushService

        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)
        assertNull(actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = uuid(), session = FakeWebSocketSession()))
    }

    /** Verifies that a ticket generated on one instance can be redeemed to connect on another instance. */
    @Test
    fun ticketIsRedeemableAcrossInstances() = runServerTest {
        val pushService = dependency.get().pushService
        val otherInstance = createOtherInstance(fcmService = NoOpFcmService)
        val deviceUuid = uuid()

        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)

        assertEquals(expected = FakeData.adminUser.uuid, actual = otherInstance.addConnection(ticketUuid = ticket, deviceUuid = deviceUuid, session = FakeWebSocketSession()))
        assertNull(actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = deviceUuid, session = FakeWebSocketSession()))
    }

    /** Verifies that FCM delivery skips devices connected via WebSocket on any instance and targets only offline ones. */
    @Test
    fun fcmSkipsDevicesConnectedOnAnyInstance() = runServerTest {
        val useCases = dependency.get().useCases
        val pushService = dependency.get().pushService
        val fakeFcmService = FakeFcmService()
        val otherInstance = createOtherInstance(fcmService = fakeFcmService)

        val connectedDeviceUuid = uuid()
        val offlineDeviceUuid = uuid()
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = FakeData.adminUser.uuid, registration = DeviceToken(deviceUuid = connectedDeviceUuid, token = "connected-token")))
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = FakeData.adminUser.uuid, registration = DeviceToken(deviceUuid = offlineDeviceUuid, token = "offline-token")))

        val connectedSession = FakeWebSocketSession()
        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = connectedDeviceUuid, session = connectedSession))

        val notification = FakeData.notification

        otherInstance.sendNotification(pushPayload = notification)
        assertEquals(expected = listOf("offline-token"), actual = withTimeout(timeMillis = 5_000L) { fakeFcmService.multicasts.receive() })

        assertTrue(actual = pushService.removeConnection(userUuid = FakeData.adminUser.uuid, deviceUuid = connectedDeviceUuid, session = connectedSession))
        otherInstance.sendNotification(pushPayload = notification)
        assertEquals(expected = setOf("connected-token", "offline-token"), actual = withTimeout(timeMillis = 5_000L) { fakeFcmService.multicasts.receive() }.toSet())
    }

    /** Verifies that a notification left unacknowledged on a WebSocket connection is sent via FCM to that device once the connection is removed. */
    @Test
    fun unacknowledgedNotificationIsSentViaFcmWhenTheConnectionIsRemoved() = runServerTest {
        val useCases = dependency.get().useCases
        val fakeFcmService = FakeFcmService()
        val pushService = createOtherInstance(fcmService = fakeFcmService)
        val deviceUuid = uuid()
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = FakeData.adminUser.uuid, registration = DeviceToken(deviceUuid = deviceUuid, token = "token")))
        val session = FakeWebSocketSession()
        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = deviceUuid, session = session))
        pushService.start()

        assertTrue(actual = useCases.notificationsUseCases.saveAdminEntityNotification())
        assertNull(actual = withTimeoutOrNull(timeMillis = 1_000L) { fakeFcmService.multicasts.receive() })

        assertTrue(actual = pushService.removeConnection(userUuid = FakeData.adminUser.uuid, deviceUuid = deviceUuid, session = session))
        assertEquals(expected = listOf("token"), actual = withTimeout(timeMillis = 5_000L) { fakeFcmService.multicasts.receive() })
        pushService.stop()
    }

    /** Verifies that a notification saved before a WebSocket connection was added is not sent via FCM again once that connection is removed. */
    @Test
    fun notificationSavedBeforeTheConnectionIsNotSentViaFcmAgain() = runServerTest {
        val useCases = dependency.get().useCases
        val fakeFcmService = FakeFcmService()
        val pushService = createOtherInstance(fcmService = fakeFcmService)
        val deviceUuid = uuid()
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = FakeData.adminUser.uuid, registration = DeviceToken(deviceUuid = deviceUuid, token = "token")))
        pushService.start()
        assertTrue(actual = useCases.notificationsUseCases.saveAdminEntityNotification())
        assertEquals(expected = listOf("token"), actual = withTimeout(timeMillis = 5_000L) { fakeFcmService.multicasts.receive() })

        val session = FakeWebSocketSession()
        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = deviceUuid, session = session))
        assertTrue(actual = pushService.removeConnection(userUuid = FakeData.adminUser.uuid, deviceUuid = deviceUuid, session = session))

        assertNull(actual = withTimeoutOrNull(timeMillis = 1_000L) { fakeFcmService.multicasts.receive() })
        pushService.stop()
    }

    /** Verifies that nothing is delivered via FCM while the push Firebase flag is off. */
    @Test
    fun fcmIsSkippedWhilePushFirebaseIsDisabled() = runServerTest {
        ServerFlags.set { it.copy(pushFirebase = false) }
        val useCases = dependency.get().useCases
        val fakeFcmService = FakeFcmService()
        val pushService = createOtherInstance(fcmService = fakeFcmService)
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = FakeData.adminUser.uuid, registration = DeviceToken(deviceUuid = uuid(), token = "token")))

        pushService.sendNotification(pushPayload = FakeData.notification)

        delay(timeMillis = 200)
        assertTrue(actual = fakeFcmService.multicasts.tryReceive().isFailure)
    }

    /** Verifies that a notification saved on another instance is delivered over this instance's WebSocket connection. */
    @Test
    fun webSocketDeliversNotificationsSavedOnAnotherInstance() = runServerTest {
        val pushService = dependency.get().pushService
        val session = FakeWebSocketSession()
        pushService.start()

        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = uuid(), session = session))
        awaitUntil { instanceSignal.subscriptions.value > 0 }

        val otherGateways = Gateways(database = database.get(), instanceSignal = instanceSignal, fileStorage = NoOpFileStorage)
        assertTrue(actual = otherGateways.notificationsUseCases.saveAdminEntityNotification())

        awaitUntil { session.sent }
        assertTrue(actual = session.sent)
        pushService.stop()
    }

    /** Verifies that acknowledging a push succeeds once and fails on a repeated acknowledgement. */
    @Test
    fun acknowledgePush() = runServerTest {
        val pushService = dependency.get().pushService
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases

        assertTrue(actual = notificationsUseCases.saveAdminEntityNotification())
        val notification = assertNotNull(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).first().singleOrNull())
        assertTrue(actual = pushService.acknowledgePush(pushUuid = notification.uuid))
        assertFalse(actual = pushService.acknowledgePush(pushUuid = notification.uuid))
    }

    /** Verifies that tokens FCM reports as no longer registered are removed, while the rest are kept. */
    @Test
    fun unregisteredFcmTokensAreRemoved() = runServerTest {
        val useCases = dependency.get().useCases
        val fakeFcmService = FakeFcmService(unregisteredTokens = setOf("stale-token"))
        val pushService = createOtherInstance(fcmService = fakeFcmService)

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = FakeData.adminUser.uuid, registration = DeviceToken(deviceUuid = uuid(), token = "stale-token")))
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = FakeData.adminUser.uuid, registration = DeviceToken(deviceUuid = uuid(), token = "live-token")))

        pushService.sendNotification(pushPayload = FakeData.notification)
        assertEquals(expected = setOf("stale-token", "live-token"), actual = withTimeout(timeMillis = 5_000L) { fakeFcmService.multicasts.receive() }.toSet())

        awaitUntil { useCases.deviceTokenUseCases.getTokens(userUuid = FakeData.adminUser.uuid).successData().none { it.token == "stale-token" } }
        assertEquals(expected = listOf("live-token"), actual = useCases.deviceTokenUseCases.getTokens(userUuid = FakeData.adminUser.uuid).successData().map { it.token })
    }

    /** Verifies that a WebSocket session failing every delivery attempt is dropped, along with its connection presence. */
    @Test
    fun failingSessionIsDropped() = runServerTest {
        ServerConfigs.set { it.copy(pushMaxAttempts = 1, pushRetryDelay = 1L) }
        val useCases = dependency.get().useCases
        val pushService = dependency.get().pushService
        val deviceUuid = uuid()
        val deadSession = FakeWebSocketSession(fail = true)

        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = deviceUuid, session = deadSession))
        assertEquals(expected = listOf(deviceUuid), actual = useCases.connectionUseCases.getConnectedDeviceUuids(userUuid = FakeData.adminUser.uuid))

        pushService.sendNotification(pushPayload = FakeData.notification)

        awaitUntil { useCases.connectionUseCases.getConnectedDeviceUuids(userUuid = FakeData.adminUser.uuid).isEmpty() }
        assertFalse(actual = pushService.removeConnection(userUuid = FakeData.adminUser.uuid, deviceUuid = deviceUuid, session = deadSession))
    }

    /** Verifies that starting the service is a no-op while the push socket and push Firebase flags are off, so saved notifications are not dispatched to connected sessions. */
    @Test
    fun startIsNoOpWhenPushIsDisabled() = runServerTest {
        assertTrue(actual = dependency.get().useCases.notificationsUseCases.saveAdminEntityNotification())
        ServerFlags.set { it.copy(pushSocket = false, pushFirebase = false) }
        val pushService = dependency.get().pushService
        val session = FakeWebSocketSession()
        pushService.start()

        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = uuid(), session = session))

        delay(timeMillis = 200)
        assertFalse(actual = session.sent)
        pushService.stop()
    }

    /** Verifies that a started service stops saving and dispatching notifications when the push socket and push Firebase flags turn off, and resumes when they turn back on. */
    @Test
    fun startedServiceFollowsItsFlag() = runServerTest {
        val pushService = dependency.get().pushService
        val session = FakeWebSocketSession()
        pushService.start()

        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = uuid(), session = session))
        awaitUntil { instanceSignal.subscriptions.value > 0 }

        ServerFlags.set { it.copy(pushSocket = false, pushFirebase = false) }
        awaitUntil { instanceSignal.subscriptions.value == 0 }
        assertFalse(actual = dependency.get().useCases.notificationsUseCases.saveAdminEntityNotification())
        delay(timeMillis = 200)
        assertFalse(actual = session.sent)

        ServerFlags.set { it.copy(pushSocket = true, pushFirebase = true) }
        awaitUntil { instanceSignal.subscriptions.value > 0 }
        assertTrue(actual = dependency.get().useCases.notificationsUseCases.saveAdminEntityNotification())
        awaitUntil { session.sent }
        pushService.stop()
    }

    /** Verifies that a started service stops dispatching saved notifications to connected sessions when the push socket flag turns off, and resumes when it turns back on. */
    @Test
    fun startedServiceFollowsItsSocketFlag() = runServerTest {
        val pushService = dependency.get().pushService
        val session = FakeWebSocketSession()
        pushService.start()

        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = uuid(), session = session))
        awaitUntil { instanceSignal.subscriptions.value > 0 }

        ServerFlags.set { it.copy(pushSocket = false) }
        awaitUntil { instanceSignal.subscriptions.value == 0 }
        assertTrue(actual = dependency.get().useCases.notificationsUseCases.saveAdminEntityNotification())
        delay(timeMillis = 200)
        assertFalse(actual = session.sent)

        ServerFlags.set { it.copy(pushSocket = true) }
        awaitUntil { instanceSignal.subscriptions.value > 0 }
        assertTrue(actual = dependency.get().useCases.notificationsUseCases.saveAdminEntityNotification())
        awaitUntil { session.sent }
        pushService.stop()
    }

    /** Verifies that a saved notification is sent via FCM to a user without a WebSocket connection, and stays pending for its acknowledgement. */
    @Test
    fun savedNotificationIsSentViaFcm() = runServerTest {
        val useCases = dependency.get().useCases
        val fakeFcmService = FakeFcmService()
        val pushService = createOtherInstance(fcmService = fakeFcmService)
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = FakeData.adminUser.uuid, registration = DeviceToken(deviceUuid = uuid(), token = "token")))
        pushService.start()

        assertTrue(actual = useCases.notificationsUseCases.saveAdminEntityNotification())

        assertEquals(expected = listOf("token"), actual = withTimeout(timeMillis = 5_000L) { fakeFcmService.multicasts.receive() })
        assertEquals(expected = listOf(FakeData.adminEntityNotification), actual = useCases.notificationsUseCases.getAdminEntityNotifications())
        pushService.stop()
    }

    /** Verifies that a silent notification is not sent via FCM to the device that made the change nor to web devices, while a shown one is sent to every device. */
    @Test
    fun silentNotificationSkipsTheAuthorDeviceAndWebDevices() = runServerTest {
        val useCases = dependency.get().useCases
        val fakeFcmService = FakeFcmService()
        val pushService = createOtherInstance(fcmService = fakeFcmService)
        val authorDeviceUuid = uuid()
        val adminUuid = FakeData.adminUser.uuid
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = adminUuid, registration = DeviceToken(deviceUuid = authorDeviceUuid, token = "author", os = OS.Android)))
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = adminUuid, registration = DeviceToken(deviceUuid = uuid(), token = "phone", os = OS.Android)))
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = adminUuid, registration = DeviceToken(deviceUuid = uuid(), token = "web", os = OS.Web)))
        pushService.start()

        assertTrue(
            actual = useCases.notificationsUseCases.saveNotification(
                title = "title",
                description = "description",
                entityType = EntityType.TASK,
                entityUuid = uuid(),
                author = Author(userUuid = adminUuid, deviceUuid = authorDeviceUuid)
            )
        )
        assertEquals(expected = listOf("phone"), actual = withTimeout(timeMillis = 5_000L) { fakeFcmService.multicasts.receive() })

        assertTrue(actual = useCases.notificationsUseCases.saveAdminEntityNotification())
        assertEquals(expected = setOf("author", "phone", "web"), actual = withTimeout(timeMillis = 5_000L) { fakeFcmService.multicasts.receive() }.toSet())
        pushService.stop()
    }

    /** Verifies that, while the push socket flag is off, a saved notification is sent via FCM to every device of its user and then deleted. */
    @Test
    fun savedNotificationIsDeletedOnceSentWhilePushSocketIsDisabled() = runServerTest {
        val useCases = dependency.get().useCases
        val fakeFcmService = FakeFcmService()
        val pushService = createOtherInstance(fcmService = fakeFcmService)
        val deviceUuid = uuid()
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.deviceTokenUseCases.registerToken(userUuid = FakeData.adminUser.uuid, registration = DeviceToken(deviceUuid = deviceUuid, token = "token")))
        val ticket = pushService.generateTicket(userUuid = FakeData.adminUser.uuid)
        assertNotNull(actual = ticket)
        assertEquals(expected = FakeData.adminUser.uuid, actual = pushService.addConnection(ticketUuid = ticket, deviceUuid = deviceUuid, session = FakeWebSocketSession()))
        ServerFlags.set { it.copy(pushSocket = false) }
        pushService.start()

        assertTrue(actual = useCases.notificationsUseCases.saveAdminEntityNotification())

        assertEquals(expected = listOf("token"), actual = withTimeout(timeMillis = 5_000L) { fakeFcmService.multicasts.receive() })
        awaitUntil { useCases.notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).first().isEmpty() }
        pushService.stop()
    }

    /**
     * Creates a second [PushManager] sharing this test's database, simulating another server instance.
     *
     * @param fcmService The FCM service the other instance delivers through.
     * @return The other [PushManager] instance.
     */
    private suspend fun createOtherInstance(fcmService: FcmService): PushManager {
        val useCases = dependency.get().useCases
        return PushManager(
            deviceTokenUseCases = useCases.deviceTokenUseCases,
            notificationsUseCases = useCases.notificationsUseCases,
            ticketUseCases = useCases.ticketUseCases,
            connectionUseCases = useCases.connectionUseCases,
            fcmService = fcmService
        )
    }
}
