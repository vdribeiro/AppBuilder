package com.app.builder.domain.gateway.notificationpreference

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.NotificationPreference
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class NotificationPreferenceRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** Verifies that executing a notification preferences sync job stores the preferences of the server for the user of the job. */
    @Test
    fun executeSyncNotificationPreferences() = runUnitTest {
        val preference = NotificationPreference(entityType = EntityType.TASK, shown = true)
        mockServer.notificationPreferences = listOf(preference)
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)

        val job = Job(userUuid = FakeData.adminUser.uuid, entityType = EntityType.NOTIFICATION, type = Job.Type.GET)
        assertTrue(actual = graph.repositories.notificationPreferenceRepository.executeSyncNotificationPreferences(job = job) is JobResult.Success)

        assertEquals(expected = listOf(preference), actual = graph.useCases.notificationPreferenceUseCases.observeNotificationPreferences().first())
    }

    /** Verifies that executing a notification preference upsert job fails without a payload and stores the preference the server answers with. */
    @Test
    fun executeUpsertNotificationPreference() = runUnitTest {
        val preference = NotificationPreference(entityType = EntityType.BUILDING, shown = true)
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val repository = graph.repositories.notificationPreferenceRepository

        val job = Job(userUuid = FakeData.adminUser.uuid, entityUuid = FakeData.adminUser.uuid, entityType = EntityType.NOTIFICATION, type = Job.Type.POST)
        assertTrue(actual = repository.executeUpsertNotificationPreference(job = job) is JobResult.Error)
        assertTrue(actual = repository.executeUpsertNotificationPreference(job = job.copy(payload = encode(value = preference))) is JobResult.Success)

        assertEquals(expected = listOf(preference), actual = graph.useCases.notificationPreferenceUseCases.observeNotificationPreferences().first())
    }

    /** Verifies that saving a notification preference stores it for the user and queues a job posting it to the server. */
    @Test
    fun setNotificationPreferenceQueuesThePost() = runUnitTest {
        ClientFlags.set { it.copy(scheduler = true) }
        val graph = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val useCases = graph.useCases.notificationPreferenceUseCases

        useCases.setNotificationPreference(entityType = EntityType.TASK, shown = true)

        assertEquals(expected = listOf(EntityType.TASK to true), actual = useCases.observeNotificationPreferences().first().map { it.entityType to it.shown })
        val jobs = dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()
        assertTrue(actual = jobs.any { it.entityType == EntityType.NOTIFICATION && it.type == Job.Type.POST && it.userUuid == FakeData.adminUser.uuid })
    }
}
