package com.app.builder.domain.usecase.notification

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeout
import org.jetbrains.exposed.v1.r2dbc.update
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.NotificationTable
import com.app.builder.domain.EntityType
import com.app.builder.domain.PushPayload
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class NotificationsUseCasesTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(pushSocket = true) }
    }

    /** Verifies that a notification can be saved, observed, and deleted. */
    @Test
    fun crudNotification() = runServerTest {
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases

        val userUuid = FakeData.adminUser.uuid
        assertEquals(expected = emptyList(), actual = notificationsUseCases.getAdminEntityNotifications())
        assertTrue(actual = notificationsUseCases.saveAdminEntityNotification())
        assertEquals(expected = listOf(FakeData.adminEntityNotification), actual = notificationsUseCases.getAdminEntityNotifications())
        val saved = assertNotNull(actual = notificationsUseCases.observeNotifications(userUuid = userUuid).first().singleOrNull())
        assertTrue(actual = notificationsUseCases.deleteNotification(notificationUuid = saved.uuid))
        assertEquals(expected = emptyList(), actual = notificationsUseCases.getAdminEntityNotifications())
    }

    /** Verifies that a saved notification is emitted to the saved notifications observer. */
    @Test
    fun savedNotificationIsEmitted() = runServerTest {
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases

        coroutineScope {
            val saved = async(start = CoroutineStart.UNDISPATCHED) { notificationsUseCases.observeSavedNotifications().first() }
            assertTrue(actual = notificationsUseCases.saveAdminEntityNotification())
            val notification = assertIs<PushPayload.EntityNotification>(value = withTimeout(timeMillis = 5_000L) { saved.await() })
            assertEquals(expected = FakeData.adminEntityNotification, actual = notification.copy(uuid = FakeData.adminEntityNotification.uuid))
        }
    }

    /** Verifies that a notification is not saved while the push socket and push Firebase flags are off. */
    @Test
    fun saveNotificationIsNoOpWhenPushIsDisabled() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = false) }
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases

        assertFalse(actual = notificationsUseCases.saveAdminEntityNotification())
        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).firstOrNull().orEmpty().isEmpty())
    }

    /** Verifies that a stored notification with an unknown entity type is left out of the pending notifications. */
    @Test
    fun unknownStoredEntityTypeIsSkipped() = runServerTest {
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases
        assertTrue(actual = notificationsUseCases.saveAdminEntityNotification())

        database.get().safeTransaction {
            NotificationTable.update { it[NotificationTable.entityType] = "UNKNOWN" }
        }.getOrThrow()

        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).first().isEmpty())
    }

    /** Verifies that a database failure while reading the pending notifications emits no notifications. */
    @Test
    fun databaseFailureEmitsNoNotifications() = runServerTest {
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases
        assertTrue(actual = notificationsUseCases.saveAdminEntityNotification())
        database.get().reset()

        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).first().isEmpty())
    }

    /** Verifies that a notification is shown only to the owner of the entity when another user changed it, is silent for every other user, and carries the author's device for the author's user. */
    @Test
    fun saveNotificationShowsOnlyTheOwnerAChangeByAnotherUser() = runServerTest {
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases
        val deviceUuid = uuid()

        suspend fun save(author: Author?) = assertTrue(
            actual = notificationsUseCases.saveNotification(
                title = "title",
                description = "description",
                entityType = EntityType.TIME_PUNCH,
                entityUuid = uuid(),
                ownerUuid = FakeData.user.uuid,
                author = author
            )
        )
        suspend fun latest(userUuid: Uuid) = notificationsUseCases.observeNotifications(userUuid = userUuid).first()
            .filterIsInstance<PushPayload.EntityNotification>()
            .also { pending -> pending.forEach { notificationsUseCases.deleteNotification(notificationUuid = it.uuid) } }
            .single()

        save(author = Author(userUuid = FakeData.adminUser.uuid, deviceUuid = deviceUuid))
        with(receiver = latest(userUuid = FakeData.user.uuid)) {
            assertFalse(actual = silent)
            assertNull(actual = authorDeviceUuid)
        }
        with(receiver = latest(userUuid = FakeData.adminUser.uuid)) {
            assertTrue(actual = silent)
            assertEquals(expected = deviceUuid, actual = authorDeviceUuid)
        }

        save(author = Author(userUuid = FakeData.user.uuid, deviceUuid = deviceUuid))
        with(receiver = latest(userUuid = FakeData.user.uuid)) {
            assertTrue(actual = silent)
            assertEquals(expected = deviceUuid, actual = authorDeviceUuid)
        }
        with(receiver = latest(userUuid = FakeData.adminUser.uuid)) {
            assertTrue(actual = silent)
            assertNull(actual = authorDeviceUuid)
        }

        save(author = null)
        assertFalse(actual = latest(userUuid = FakeData.user.uuid).silent)
        assertTrue(actual = latest(userUuid = FakeData.adminUser.uuid).silent)
    }
}
