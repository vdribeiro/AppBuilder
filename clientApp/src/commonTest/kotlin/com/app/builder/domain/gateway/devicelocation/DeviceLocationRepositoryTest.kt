package com.app.builder.domain.gateway.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class DeviceLocationRepositoryTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
        mockServer.deviceLocations = listOf(FakeData.deviceLocation)
    }

    /** Verifies that executing a device locations sync job succeeds, records the last sync timestamp, and populates the device location list. */
    @Test
    fun executeSyncDeviceLocations() = runUnitTest {
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .deviceLocationUseCases
        val deviceLocationRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .deviceLocationRepository
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.DEVICE_LOCATIONS_LAST_SYNC_UTC))
        assertTrue(actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty().isEmpty())

        val jobResult = deviceLocationRepository.executeSyncDeviceLocations(job = Job(userUuid = Uuid.NIL, entityType = EntityType.DEVICE_LOCATION, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Success)

        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.DEVICE_LOCATIONS_LAST_SYNC_UTC))
        assertEquals(expected = listOf(element = FakeData.deviceLocation), actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty())
    }

    /** Verifies that executing a device locations sync job fails when the http client flag is disabled. */
    @Test
    fun executeSyncDeviceLocationsOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val deviceLocationRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .deviceLocationRepository

        val jobResult = deviceLocationRepository.executeSyncDeviceLocations(job = Job(userUuid = Uuid.NIL, entityType = EntityType.DEVICE_LOCATION, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that executing an upsert device location job fails without a payload and succeeds once the device location is encoded into it. */
    @Test
    fun executeUpsertDeviceLocation() = runUnitTest {
        val deviceLocationUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .deviceLocationUseCases
        val deviceLocationRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .deviceLocationRepository

        assertNull(actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull())

        val deviceLocation = FakeData.deviceLocation.copy(provider = "network")
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.DEVICE_LOCATION, type = Job.Type.POST)
        assertTrue(actual = deviceLocationRepository.executeUpsertDeviceLocation(job = job) is JobResult.Error)

        val jobResult = deviceLocationRepository.executeUpsertDeviceLocation(job = job.copy(payload = encode(value = deviceLocation)))
        assertTrue(actual = jobResult is JobResult.Success)

        assertEquals(expected = deviceLocation, actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull())
    }

    /** Verifies that executing an upsert device location job fails when the http client flag is disabled. */
    @Test
    fun executeUpsertDeviceLocationOffline() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }
        val deviceLocationRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .deviceLocationRepository

        val job = Job(
            userUuid = Uuid.NIL,
            entityType = EntityType.DEVICE_LOCATION,
            type = Job.Type.POST,
            payload = encode(value = FakeData.deviceLocation)
        )
        val jobResult = deviceLocationRepository.executeUpsertDeviceLocation(job = job)
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /**
     * Lists the jobs queued in the scheduler, in every state.
     *
     * @return The queued jobs, oldest first.
     */
    private suspend fun queuedJobs(): List<database.Job> = dependency.get()
        .database
        .jobQueries
        .getJobsByState(states = Job.State.entries)
        .awaitAsList()

    /** The account of [FakeData.user], which owns [FakeData.deviceLocation], granted to read and create its own device locations. */
    private val ownerAccount = FakeData.account.copy(
        permissions = mapOf(PermissionType.DEVICE_LOCATION to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.MINE))
    )

    /** Verifies that requesting a device location list sync and a single device location sync queues a get job for each. */
    @Test
    fun syncDeviceLocationsQueuesGetJobs() = runUnitTest {
        val deviceLocationRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .deviceLocationRepository

        deviceLocationRepository.syncDeviceLocations()
        deviceLocationRepository.syncDeviceLocation(uuid = FakeData.deviceLocation.uuid)

        val jobs = queuedJobs().filter { it.entityType == EntityType.DEVICE_LOCATION && it.type == Job.Type.GET }
        assertEquals(expected = setOf(null, FakeData.deviceLocation.uuid), actual = jobs.map { it.entityUuid }.toSet())
    }

    /** Verifies that a user granted to read its own device locations syncs with its own watermark and observes only its own device locations. */
    @Test
    fun readOwnRows() = runUnitTest {
        val adminDeviceLocation = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)
        dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = adminDeviceLocation)

        val userDependency = dependency.get().getUserDependency(account = ownerAccount)
        val deviceLocationUseCases = userDependency.useCases.deviceLocationUseCases
        val deviceLocationRepository = userDependency.repositories.deviceLocationRepository

        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.DEVICE_LOCATION, type = Job.Type.GET)
        assertTrue(actual = deviceLocationRepository.executeSyncDeviceLocations(job = job) is JobResult.Success)
        assertNotNull(actual = AppFile.sync.watermark(key = SyncFile.Key.OWN_DEVICE_LOCATIONS_LAST_SYNC_UTC, userUuid = FakeData.account.userUuid))
        assertNull(actual = AppFile.sync.watermark(key = SyncFile.Key.DEVICE_LOCATIONS_LAST_SYNC_UTC))

        assertEquals(expected = listOf(element = FakeData.deviceLocation), actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.deviceLocation, actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull())
        assertNull(actual = deviceLocationUseCases.observeDeviceLocation(uuid = adminDeviceLocation.uuid).firstOrNull())
    }

    /** Verifies that a user without any device location permission observes no device locations, queues no sync and fails every sync job. */
    @Test
    fun withoutReadPermission() = runUnitTest {
        dependency.get().database.deviceLocationQueries.upsertDeviceLocation(DeviceLocation = FakeData.deviceLocation.toDeviceLocationSchema())
        val userDependency = dependency.get().getUserDependency(account = FakeData.account)
        val deviceLocationUseCases = userDependency.useCases.deviceLocationUseCases
        val deviceLocationRepository = userDependency.repositories.deviceLocationRepository

        assertEquals(expected = emptyList(), actual = deviceLocationUseCases.observeDeviceLocations().firstOrNull())
        assertNull(actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull())

        deviceLocationRepository.syncDeviceLocations()
        deviceLocationRepository.syncDeviceLocation(uuid = FakeData.deviceLocation.uuid)
        assertTrue(actual = queuedJobs().isEmpty())

        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.deviceLocation.uuid, entityType = EntityType.DEVICE_LOCATION, type = Job.Type.GET)
        assertTrue(actual = deviceLocationRepository.executeSyncDeviceLocations(job = job) is JobResult.Error)
        assertTrue(actual = deviceLocationRepository.executeSyncDeviceLocation(job = job) is JobResult.Error)
    }

    /** Verifies that an upsert job succeeds for a user granted to create its own device locations, and fails for a user granted none of the create and delete actions. */
    @Test
    fun executeUpsertDeviceLocationNeedsAWriteAction() = runUnitTest {
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.DEVICE_LOCATION, type = Job.Type.POST, payload = encode(value = FakeData.deviceLocation))
        val owner = dependency.get().getUserDependency(account = ownerAccount).repositories.deviceLocationRepository
        assertTrue(actual = owner.executeUpsertDeviceLocation(job = job) is JobResult.Success)

        val readOnlyAccount = FakeData.account.copy(permissions = mapOf(PermissionType.DEVICE_LOCATION to PermissionType.DEVICE_LOCATION.readOnly))
        val reader = dependency.get().getUserDependency(account = readOnlyAccount).repositories.deviceLocationRepository
        assertTrue(actual = reader.executeUpsertDeviceLocation(job = job) is JobResult.Error)
    }

    /** Verifies that a device locations sync keeps a local device location that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncDeviceLocationsResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val deviceLocationUseCases = userDependency.useCases.deviceLocationUseCases
        val deviceLocationRepository = userDependency.repositories.deviceLocationRepository
        val deviceLocationDao = dependency.get().database.deviceLocationQueries
        val job = Job(userUuid = Uuid.NIL, entityType = EntityType.DEVICE_LOCATION, type = Job.Type.GET)

        val newer = FakeData.deviceLocation.copy(modifiedAt = FakeData.deviceLocation.modifiedAt + 1.hours, provider = "network")
        deviceLocationDao.upsertDeviceLocation(DeviceLocation = newer.toDeviceLocationSchema())
        assertTrue(actual = deviceLocationRepository.executeSyncDeviceLocations(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull())

        val older = FakeData.deviceLocation.copy(modifiedAt = FakeData.deviceLocation.modifiedAt - 1.hours, provider = "network")
        deviceLocationDao.upsertDeviceLocation(DeviceLocation = older.toDeviceLocationSchema())
        assertTrue(actual = deviceLocationRepository.executeSyncDeviceLocations(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.deviceLocation, actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull())
    }

    /** Verifies that a single device location sync keeps a local device location that is newer than the remote one, and replaces one that is older. */
    @Test
    fun executeSyncDeviceLocationResolvesConflictsByModificationTime() = runUnitTest {
        val userDependency = dependency.get().getUserDependency(account = FakeData.adminAccount)
        val deviceLocationUseCases = userDependency.useCases.deviceLocationUseCases
        val deviceLocationRepository = userDependency.repositories.deviceLocationRepository
        val deviceLocationDao = dependency.get().database.deviceLocationQueries
        val job = Job(userUuid = Uuid.NIL, entityUuid = FakeData.deviceLocation.uuid, entityType = EntityType.DEVICE_LOCATION, type = Job.Type.GET)

        val newer = FakeData.deviceLocation.copy(modifiedAt = FakeData.deviceLocation.modifiedAt + 1.hours, provider = "network")
        deviceLocationDao.upsertDeviceLocation(DeviceLocation = newer.toDeviceLocationSchema())
        assertTrue(actual = deviceLocationRepository.executeSyncDeviceLocation(job = job) is JobResult.Success)
        assertEquals(expected = newer, actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull())

        val older = FakeData.deviceLocation.copy(modifiedAt = FakeData.deviceLocation.modifiedAt - 1.hours, provider = "network")
        deviceLocationDao.upsertDeviceLocation(DeviceLocation = older.toDeviceLocationSchema())
        assertTrue(actual = deviceLocationRepository.executeSyncDeviceLocation(job = job) is JobResult.Success)
        assertEquals(expected = FakeData.deviceLocation, actual = deviceLocationUseCases.observeDeviceLocation(uuid = FakeData.deviceLocation.uuid).firstOrNull())
    }

    /** Verifies that a single device location sync job without an entity UUID fails. */
    @Test
    fun executeSyncDeviceLocationWithoutEntityUuid() = runUnitTest {
        val deviceLocationRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .deviceLocationRepository

        val jobResult = deviceLocationRepository.executeSyncDeviceLocation(job = Job(userUuid = Uuid.NIL, entityType = EntityType.DEVICE_LOCATION, type = Job.Type.GET))
        assertTrue(actual = jobResult is JobResult.Error)
    }

    /** Verifies that a device locations sync whose watermark is older than the tombstone retention runs a full sync, keeping the received device location and deleting the local device locations it didn't receive, deleted ones included. */
    @Test
    fun executeSyncDeviceLocationsWithExpiredWatermarkRunsAFullSync() = runUnitTest {
        val deviceLocationRepository = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .repositories
            .deviceLocationRepository
        val deviceLocationDao = dependency.get().database.deviceLocationQueries
        val removed = FakeData.deviceLocation.copy(uuid = uuid())
        val purged = FakeData.deviceLocation.copy(uuid = uuid(), deletedAt = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.days)
        listOf(FakeData.deviceLocation, removed, purged).forEach { deviceLocationDao.upsertDeviceLocation(DeviceLocation = it.toDeviceLocationSchema()) }
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.DEVICE_LOCATIONS_LAST_SYNC_UTC) to expired) }

        val jobResult = deviceLocationRepository.executeSyncDeviceLocations(job = Job(userUuid = Uuid.NIL, entityType = EntityType.DEVICE_LOCATION, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = setOf(element = FakeData.deviceLocation.uuid), actual = deviceLocationDao.getDeviceLocationUuids().awaitAsList().toSet())
    }

    /** Verifies that a full sync of the own device locations, run after an expired watermark, deletes the own device locations it didn't receive and keeps the ones of other users. */
    @Test
    fun executeSyncOwnDeviceLocationsWithExpiredWatermarkKeepsOtherUsers() = runUnitTest {
        val deviceLocationRepository = dependency.get()
            .getUserDependency(account = ownerAccount)
            .repositories
            .deviceLocationRepository
        val deviceLocationDao = dependency.get().database.deviceLocationQueries
        val ownRemoved = FakeData.deviceLocation.copy(uuid = uuid())
        val otherUser = FakeData.deviceLocation.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)
        listOf(ownRemoved, otherUser).forEach { deviceLocationDao.upsertDeviceLocation(DeviceLocation = it.toDeviceLocationSchema()) }
        val expired = (now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes).toString()
        AppFile.sync.save { mapOf(AppFile.sync.name(key = SyncFile.Key.OWN_DEVICE_LOCATIONS_LAST_SYNC_UTC, userUuid = FakeData.account.userUuid) to expired) }

        val jobResult = deviceLocationRepository.executeSyncDeviceLocations(job = Job(userUuid = Uuid.NIL, entityType = EntityType.DEVICE_LOCATION, type = Job.Type.GET))

        assertTrue(actual = jobResult is JobResult.Success)
        assertEquals(expected = setOf(FakeData.deviceLocation.uuid, otherUser.uuid), actual = deviceLocationDao.getDeviceLocationUuids().awaitAsList().toSet())
    }
}
