package com.app.builder.domain.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.uuid.Uuid
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.domain.EntityType
import com.app.builder.domain.PushPayload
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

    /** Verifies that handling a [PushPayload.Flags] payload queues a GET job for client feature flags. */
    @Test
    fun handleFlagsPayload() = runUnitTest {
        val jobDao = dependency.get().database.jobQueries

        handlePushPayload(payload = PushPayload.Flags())
        val jobs = jobDao.getJobsByState(states = Job.State.entries).awaitAsList()

        assertNotNull(actual = jobs.find { it.entityType == EntityType.CLIENT_FLAG && it.type == Job.Type.GET })
    }

    /** Verifies that handling a [PushPayload.Configs] payload queues a GET job for client remote configs. */
    @Test
    fun handleConfigsPayload() = runUnitTest {
        val jobDao = dependency.get().database.jobQueries

        handlePushPayload(payload = PushPayload.Configs())
        val jobs = jobDao.getJobsByState(states = Job.State.entries).awaitAsList()

        assertNotNull(actual = jobs.find { it.entityType == EntityType.CLIENT_CONFIG && it.type == Job.Type.GET })
    }

    /** Verifies that handling a [PushPayload.Translations] payload queues a GET job for translations. */
    @Test
    fun handleTranslationsPayload() = runUnitTest {
        val jobDao = dependency.get().database.jobQueries

        handlePushPayload(payload = PushPayload.Translations())
        val jobs = jobDao.getJobsByState(states = Job.State.entries).awaitAsList()

        assertNotNull(actual = jobs.find { it.entityType == EntityType.TRANSLATION && it.type == Job.Type.GET })
    }

    /** The entity types whose entity notifications sync the notified entity. */
    private val syncedEntityTypes = listOf(
        EntityType.USER,
        EntityType.TASK,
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
     * Gets the GET jobs queued for the given entity.
     *
     * @param entityType The type of the entity.
     * @param entityUuid The UUID of the entity.
     * @return The GET jobs of the entity, in any state.
     */
    private suspend fun getJobs(entityType: EntityType, entityUuid: Uuid): List<Job> =
        dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()
            .filter { it.entityType == entityType && it.entityUuid == entityUuid && it.type == Job.Type.GET }

    /** Verifies that handling an entity notification with push sync on queues a GET job for the notified entity, for every synced entity type. */
    @Test
    fun handleEntityNotificationSyncsTheEntity() = runUnitTest {
        ClientFlags.set { it.copy(pushSync = true) }
        loginAdmin()

        syncedEntityTypes.forEach { entityType ->
            val entityUuid = uuid()

            handlePushPayload(payload = FakeData.entityNotification.copy(entityType = entityType, entityUuid = entityUuid))

            assertEquals(expected = 1, actual = getJobs(entityType = entityType, entityUuid = entityUuid).size, message = entityType.name)
        }
    }

    /** Verifies that handling an entity notification of an entity type that is not synced queues no job for it. */
    @Test
    fun handleEntityNotificationOfAnUnsyncedType() = runUnitTest {
        ClientFlags.set { it.copy(pushSync = true) }
        loginAdmin()
        val entityUuid = uuid()

        handlePushPayload(payload = FakeData.entityNotification.copy(entityType = EntityType.TRANSLATION, entityUuid = entityUuid))

        assertEquals(expected = emptyList(), actual = getJobs(entityType = EntityType.TRANSLATION, entityUuid = entityUuid))
    }

    /** Verifies that handling an entity notification with push sync off queues no job for the notified entity. */
    @Test
    fun handleEntityNotificationWithPushSyncOff() = runUnitTest {
        loginAdmin()
        val entityUuid = uuid()

        handlePushPayload(payload = FakeData.entityNotification.copy(entityType = EntityType.TASK, entityUuid = entityUuid))

        assertEquals(expected = emptyList(), actual = getJobs(entityType = EntityType.TASK, entityUuid = entityUuid))
    }
}
