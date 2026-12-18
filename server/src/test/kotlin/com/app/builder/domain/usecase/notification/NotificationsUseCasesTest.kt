package com.app.builder.domain.usecase.notification

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.withTimeout
import org.jetbrains.exposed.v1.r2dbc.update
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.NotificationTable
import com.app.builder.domain.EntityType
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.domain.push.PushPayload
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData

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

    /** Verifies that a notification about a registered code reaches the accounts that use NFC and not one without it, and that one about a role reaches every account. */
    @Test
    fun saveNotificationReachesNfcUsersAndEveryAccountForRoles() = runServerTest {
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases
        val noPermissions = FakeData.registrationForm(username = "no_permissions", permissions = emptyMap())
        seedUser(registrationForm = noPermissions)

        suspend fun received(entityType: EntityType, userUuid: Uuid): Int {
            assertTrue(
                actual = notificationsUseCases.saveNotification(
                    title = "title",
                    description = "description",
                    entityType = entityType,
                    entityUuid = uuid(),
                    ownerUuid = null,
                    author = null
                )
            )
            return notificationsUseCases.observeNotifications(userUuid = userUuid).first()
                .filterIsInstance<PushPayload.EntityNotification>()
                .also { pending -> pending.forEach { notificationsUseCases.deleteNotification(notificationUuid = it.uuid) } }
                .size
        }

        assertEquals(expected = 1, actual = received(entityType = EntityType.REGISTERED_CODE, userUuid = FakeData.user.uuid))
        assertEquals(expected = 0, actual = received(entityType = EntityType.REGISTERED_CODE, userUuid = noPermissions.user.uuid))
        assertEquals(expected = 1, actual = received(entityType = EntityType.ROLE, userUuid = noPermissions.user.uuid))
    }

    /** Verifies that a saved notification preference is read back, and that an older one does not replace a newer one. */
    @Test
    fun setPreferenceKeepsTheLatest() = runServerTest {
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases
        val userUuid = FakeData.adminUser.uuid
        val earlier = now()
        val preference = NotificationPreference(entityType = EntityType.TASK, shown = true, modifiedAt = earlier)

        assertEquals(expected = emptyList(), actual = notificationsUseCases.getPreferences(userUuid = userUuid).successData())
        assertEquals(expected = preference, actual = notificationsUseCases.setPreference(userUuid = userUuid, preference = preference).successData())

        val later = preference.copy(shown = false, modifiedAt = earlier + 1.minutes)
        assertEquals(expected = later, actual = notificationsUseCases.setPreference(userUuid = userUuid, preference = later).successData())
        assertEquals(expected = later, actual = notificationsUseCases.setPreference(userUuid = userUuid, preference = preference).successData())
        assertEquals(expected = listOf(later), actual = notificationsUseCases.getPreferences(userUuid = userUuid).successData())
    }

    /** Verifies that a notification about an entity without an owner is shown by default and not to the users that chose to hide its entity type, and one about an owned entity is not shown to an owner that chose not to. */
    @Test
    fun saveNotificationFollowsThePreferences() = runServerTest {
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases

        suspend fun save(entityType: EntityType, ownerUuid: Uuid?) = assertTrue(
            actual = notificationsUseCases.saveNotification(title = "title", description = "description", entityType = entityType, entityUuid = uuid(), ownerUuid = ownerUuid)
        )

        suspend fun latest(userUuid: Uuid, entityType: EntityType) = notificationsUseCases.observeNotifications(userUuid = userUuid).first()
            .filterIsInstance<PushPayload.EntityNotification>()
            .filter { it.entityType == entityType }
            .also { pending -> pending.forEach { notificationsUseCases.deleteNotification(notificationUuid = it.uuid) } }
            .single()

        save(entityType = EntityType.TASK, ownerUuid = null)
        assertFalse(actual = latest(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK).silent)
        notificationsUseCases.setPreference(userUuid = FakeData.adminUser.uuid, preference = NotificationPreference(entityType = EntityType.TASK, shown = false))
        save(entityType = EntityType.TASK, ownerUuid = null)
        assertTrue(actual = latest(userUuid = FakeData.adminUser.uuid, entityType = EntityType.TASK).silent)

        notificationsUseCases.setPreference(userUuid = FakeData.user.uuid, preference = NotificationPreference(entityType = EntityType.TIME_PUNCH, shown = false))
        save(entityType = EntityType.TIME_PUNCH, ownerUuid = FakeData.user.uuid)
        assertTrue(actual = latest(userUuid = FakeData.user.uuid, entityType = EntityType.TIME_PUNCH).silent)
    }
}
