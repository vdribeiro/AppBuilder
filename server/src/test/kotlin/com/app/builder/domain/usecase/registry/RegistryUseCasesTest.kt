package com.app.builder.domain.usecase.registry

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.create
import com.app.builder.data.database.reset
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class RegistryUseCasesTest: TestCase() {

    /** Verifies that a registry can be upserted and retrieved. */
    @Test
    fun crudRegistry() = runServerTest {
        val registryUseCases = dependency.get()
            .useCases
            .registryUseCases
        val lastSyncUtc = now() - 1.days

        assertTrue(actual = registryUseCases.getRegistries(userUuid = null, lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty())
        assertEquals(expected = Outcome.Success(data = Unit), actual = registryUseCases.upsertRegistry(registry = FakeData.registry))
        assertEquals(expected = listOf(FakeData.registry), actual = registryUseCases.getRegistries(userUuid = null, lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped())
    }

    /** Verifies that listing the registry entries of a user leaves out the entries of every other user. */
    @Test
    fun getRegistriesOfUser() = runServerTest {
        val registryUseCases = dependency.get()
            .useCases
            .registryUseCases
        val lastSyncUtc = now() - 1.days
        val userRegistry = FakeData.registry.copy(requestUuid = uuid(), userUuid = FakeData.user.uuid)

        assertEquals(expected = Outcome.Success(data = Unit), actual = registryUseCases.upsertRegistry(registry = FakeData.registry))
        assertEquals(expected = Outcome.Success(data = Unit), actual = registryUseCases.upsertRegistry(registry = userRegistry))

        assertEquals(
            expected = listOf(element = userRegistry),
            actual = registryUseCases.getRegistries(userUuid = FakeData.user.uuid, lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped()
        )
        assertEquals(
            expected = 2,
            actual = registryUseCases.getRegistries(userUuid = null, lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().size
        )
    }

    /** Verifies that fetching registries filters by the time the server stored them, however old their request time, and paginates using the receivedAt/requestUuid cursor. */
    @Test
    fun getRegistriesSinceLastSyncAndPaginated() = runServerTest {
        database.get().reset()
        database.get().create()

        val registryUseCases = dependency.get()
            .useCases
            .registryUseCases

        val old = FakeData.registry.copy(requestUuid = uuid(), requestUtc = now())
        assertEquals(expected = Outcome.Success(data = Unit), actual = registryUseCases.upsertRegistry(registry = old))
        it.scheduler.advanceTimeBy(delayTime = 10.minutes)
        val now = now()
        val recent = FakeData.registry.copy(requestUuid = uuid(), requestUtc = now - 1.days)
        assertEquals(expected = Outcome.Success(data = Unit), actual = registryUseCases.upsertRegistry(registry = recent))

        assertEquals(expected = listOf(recent), actual = registryUseCases.getRegistries(userUuid = null, lastSyncUtc = now - 1.minutes, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped())
        assertTrue(actual = registryUseCases.getRegistries(userUuid = null, lastSyncUtc = now + 1.minutes, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty())

        val firstPage = registryUseCases.getRegistries(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = 1).successData()
        assertEquals(expected = listOf(recent), actual = firstPage.unstamped())

        val secondPage = registryUseCases.getRegistries(
            userUuid = null,
            lastSyncUtc = Instant.UNIX_EPOCH,
            cursorUtc = firstPage.last().receivedAt,
            cursorUuid = firstPage.last().requestUuid,
            pageSize = 1
        ).successData()
        assertEquals(expected = listOf(old), actual = secondPage.unstamped())
    }

    /** Verifies that upserting an existing requestUuid updates the record in place instead of creating a duplicate. */
    @Test
    fun upsertRegistryUpdatesExistingEntry() = runServerTest {
        val registryUseCases = dependency.get()
            .useCases
            .registryUseCases

        assertEquals(expected = Outcome.Success(data = Unit), actual = registryUseCases.upsertRegistry(registry = FakeData.registry))
        val updated = FakeData.registry.copy(appVersion = "2.0.0")
        assertEquals(expected = Outcome.Success(data = Unit), actual = registryUseCases.upsertRegistry(registry = updated))

        val registries = registryUseCases.getRegistries(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData()
        assertEquals(expected = listOf(updated), actual = registries.unstamped())
    }

    /** Verifies that when the database fails, its read and write report [Outcome.Error] rather than an empty list or a refused write. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val registryUseCases = dependency.get()
            .useCases
            .registryUseCases
        database.get().reset()

        listOf(
            "getRegistries" to registryUseCases.getRegistries(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize),
            "upsertRegistry" to registryUseCases.upsertRegistry(registry = FakeData.registry)
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }
}
