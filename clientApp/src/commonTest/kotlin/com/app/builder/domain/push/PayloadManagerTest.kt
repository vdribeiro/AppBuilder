package com.app.builder.domain.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.uuid.Uuid
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.device.getDeviceUuid
import com.app.builder.domain.EntityType
import com.app.builder.domain.scheduler.Job
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class PayloadManagerTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /**
     * Hands a payload to the [PayloadManager] under test.
     *
     * @param payload Payload to handle.
     */
    private suspend fun handlePushPayload(payload: PushPayload) =
        (dependency.get().payloadService as PayloadManager).handlePushPayload(payload = payload)

    /** Verifies that handling a [PushPayload.Translations] payload queues a GET job for translations. */
    @Test
    fun handleTranslationsPayload() = runUnitTest {
        val jobDao = dependency.get().database.jobQueries

        handlePushPayload(payload = PushPayload.Translations())
        val jobs = jobDao.getJobsByState(states = Job.State.entries).awaitAsList()

        assertNotNull(actual = jobs.find { it.entityType == EntityType.TRANSLATION && it.type == Job.Type.GET })
    }

    /** Verifies that handling a [PushPayload.Configs] payload queues a GET job for the client feature flags and configs, and none for the server ones. */
    @Test
    fun handleConfigsPayload() = runUnitTest {
        val jobDao = dependency.get().database.jobQueries

        handlePushPayload(payload = PushPayload.Configs())
        val jobs = jobDao.getJobsByState(states = Job.State.entries).awaitAsList().filter { it.type == Job.Type.GET }

        listOf(EntityType.CLIENT_FLAG, EntityType.CLIENT_CONFIG).forEach { entityType ->
            assertNotNull(actual = jobs.find { it.entityType == entityType }, message = entityType.name)
        }
        listOf(EntityType.SERVER_FLAG, EntityType.SERVER_CONFIG).forEach { entityType ->
            assertNull(actual = jobs.find { it.entityType == entityType }, message = entityType.name)
        }
    }

    /** Verifies that handling a [PushPayload.Sync] payload queues GET jobs for the flags, the configs, the translations, the users, the accounts and the entities whose flag is on, and none for an entity whose flag is off. */
    @Test
    fun handleSyncPayload() = runUnitTest {
        ClientFlags.set { it.copy(tasks = true) }
        val jobDao = dependency.get().database.jobQueries
        loginAdmin()

        handlePushPayload(payload = PushPayload.Sync(userUuid = FakeData.adminUser.uuid))
        val jobs = jobDao.getJobsByState(states = Job.State.entries).awaitAsList().filter { it.type == Job.Type.GET }

        listOf(EntityType.CLIENT_FLAG, EntityType.CLIENT_CONFIG, EntityType.TRANSLATION, EntityType.USER, EntityType.ACCOUNT, EntityType.TASK).forEach { entityType ->
            assertNotNull(actual = jobs.find { it.entityType == entityType }, message = entityType.name)
        }
        assertNull(actual = jobs.find { it.entityType == EntityType.TIME_PUNCH })
    }

    /** The entity types whose entity notifications sync the notified entity. */
    private val syncedEntityTypes = listOf(
        EntityType.USER,
        EntityType.ACCOUNT,
        EntityType.TASK,
        EntityType.FILE,
        EntityType.TIME_PUNCH,
        EntityType.DEVICE_LOCATION,
        EntityType.EQUIPMENT,
        EntityType.BUILDING,
        EntityType.BUILDING_EQUIPMENT,
        EntityType.MATERIAL,
        EntityType.BUILDING_MATERIAL,
        EntityType.BUILDING_USER,
        EntityType.EQUIPMENT_USER,
    )

    /** Logs the admin user in. */
    private suspend fun loginAdmin() {
        dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .authenticationUseCases
            .login(credentials = FakeData.adminCredentials)
    }

    /**
     * Counts the GET jobs queued for the given entity.
     *
     * @param entityType The type of the entity.
     * @param entityUuid The UUID of the entity.
     * @return The number of GET jobs of the entity, in any state.
     */
    private suspend fun countJobs(entityType: EntityType, entityUuid: Uuid): Int =
        dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()
            .count { it.entityType == entityType && it.entityUuid == entityUuid && it.type == Job.Type.GET }

    /** Verifies that handling an entity notification with push sync on queues a GET job for the notified entity, for every synced entity type. */
    @Test
    fun handleEntityNotificationSyncsTheEntity() = runUnitTest {
        ClientFlags.set { it.copy(pushSync = true) }
        loginAdmin()

        syncedEntityTypes.forEach { entityType ->
            val entityUuid = uuid()

            handlePushPayload(payload = FakeData.entityNotification.copy(entityType = entityType, entityUuid = entityUuid))

            assertEquals(expected = 1, actual = countJobs(entityType = entityType, entityUuid = entityUuid), message = entityType.name)
        }
    }

    /** Verifies that handling a notification preferences entity notification with push sync and notifications on queues a GET job for the notification preferences. */
    @Test
    fun handleNotificationPreferencesNotificationSyncsThePreferences() = runUnitTest {
        ClientFlags.set { it.copy(pushSync = true, notifications = true) }
        loginAdmin()

        handlePushPayload(payload = FakeData.entityNotification.copy(entityType = EntityType.NOTIFICATION, entityUuid = FakeData.adminUser.uuid))
        val jobs = dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()

        assertNotNull(actual = jobs.find { it.entityType == EntityType.NOTIFICATION && it.type == Job.Type.GET })
    }

    /** Verifies that handling an entity notification of an entity type that is not synced queues no job for it. */
    @Test
    fun handleEntityNotificationOfAnUnsyncedType() = runUnitTest {
        ClientFlags.set { it.copy(pushSync = true) }
        loginAdmin()
        val entityUuid = uuid()

        handlePushPayload(payload = FakeData.entityNotification.copy(entityType = EntityType.TRANSLATION, entityUuid = entityUuid))

        assertEquals(expected = 0, actual = countJobs(entityType = EntityType.TRANSLATION, entityUuid = entityUuid))
    }

    /** Verifies that handling an entity notification with push sync off queues no job for the notified entity. */
    @Test
    fun handleEntityNotificationWithPushSyncOff() = runUnitTest {
        loginAdmin()
        val entityUuid = uuid()

        handlePushPayload(payload = FakeData.entityNotification.copy(entityType = EntityType.TASK, entityUuid = entityUuid))

        assertEquals(expected = 0, actual = countJobs(entityType = EntityType.TASK, entityUuid = entityUuid))
    }

    /** Verifies that handling a silent entity notification still syncs the notified entity. */
    @Test
    fun handleSilentEntityNotificationSyncsTheEntity() = runUnitTest {
        ClientFlags.set { it.copy(pushSync = true) }
        loginAdmin()
        val entityUuid = uuid()

        handlePushPayload(payload = FakeData.entityNotification.copy(entityType = EntityType.TASK, entityUuid = entityUuid, silent = true))

        assertEquals(expected = 1, actual = countJobs(entityType = EntityType.TASK, entityUuid = entityUuid))
    }

    /** Verifies that handling an entity notification of a change made on this device queues no job for the notified entity. */
    @Test
    fun handleEntityNotificationOfThisDeviceIsIgnored() = runUnitTest {
        ClientFlags.set { it.copy(pushSync = true) }
        loginAdmin()
        val entityUuid = uuid()

        handlePushPayload(payload = FakeData.entityNotification.copy(entityType = EntityType.TASK, entityUuid = entityUuid, silent = true, authorDeviceUuid = getDeviceUuid()))

        assertEquals(expected = 0, actual = countJobs(entityType = EntityType.TASK, entityUuid = entityUuid))
    }
}
