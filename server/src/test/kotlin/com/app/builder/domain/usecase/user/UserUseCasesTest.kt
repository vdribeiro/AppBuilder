package com.app.builder.domain.usecase.user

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

class UserUseCasesTest: TestCase() {

    /** Verifies that a user can be upserted, updated, and retrieved by UUID. */
    @Test
    fun upsertAndGetUser() = runServerTest {
        database.get().reset()
        database.get().create()

        val userUseCases = dependency.get()
            .useCases
            .userUseCases

        assertEquals(expected = Outcome.NotFound, actual = userUseCases.getUser(uuid = FakeData.user.uuid))

        assertEquals(expected = Outcome.Success(data = Unit), actual = userUseCases.upsertUser(user = FakeData.user))
        assertEquals(expected = FakeData.user, actual = userUseCases.getUser(uuid = FakeData.user.uuid).successData().unstamped())

        val renamed = FakeData.user.copy(name = "Renamed")
        assertEquals(expected = Outcome.Success(data = Unit), actual = userUseCases.upsertUser(user = renamed))
        assertEquals(expected = renamed, actual = userUseCases.getUser(uuid = FakeData.user.uuid).successData().unstamped())
    }

    /** Verifies that listing the users for one user returns that user alone. */
    @Test
    fun getUsersOfUser() = runServerTest {
        val userUseCases = dependency.get()
            .useCases
            .userUseCases

        assertEquals(
            expected = listOf(element = FakeData.user.uuid),
            actual = userUseCases.getUsers(userUuid = FakeData.user.uuid, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().map { it.uuid }
        )
        assertTrue(actual = userUseCases.getUsers(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().size > 1)
    }

    /** Verifies that fetching users since a last sync timestamp only returns users the server stored after that time, however old their modification time. */
    @Test
    fun getUsersSinceLastSync() = runServerTest {
        database.get().reset()
        database.get().create()

        val userUseCases = dependency.get()
            .useCases
            .userUseCases

        assertTrue(actual = userUseCases.getUsers(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty())

        val old = FakeData.user.copy(uuid = uuid(), modifiedAt = now(), name = "Old")
        assertEquals(expected = Outcome.Success(data = Unit), actual = userUseCases.upsertUser(user = old))
        it.scheduler.advanceTimeBy(delayTime = 10.minutes)
        val now = now()
        val recent = FakeData.user.copy(uuid = uuid(), modifiedAt = now - 1.days, name = "Recent")
        assertEquals(expected = Outcome.Success(data = Unit), actual = userUseCases.upsertUser(user = recent))

        assertEquals(expected = 2, actual = userUseCases.getUsers(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().size)
        assertEquals(expected = listOf(recent), actual = userUseCases.getUsers(userUuid = null, lastSyncUtc = now - 1.minutes, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped())
        assertTrue(actual = userUseCases.getUsers(userUuid = null, lastSyncUtc = now + 1.minutes, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty())
    }

    /** Verifies that fetching users paginates results using the cursor timestamp and UUID. */
    @Test
    fun getUsersPaginated() = runServerTest {
        database.get().reset()
        database.get().create()

        val userUseCases = dependency.get()
            .useCases
            .userUseCases

        val now = now()
        val old = FakeData.user.copy(uuid = uuid(), modifiedAt = now - 10.minutes, name = "Old")
        val recent = FakeData.user.copy(uuid = uuid(), modifiedAt = now, name = "Recent")

        assertEquals(expected = Outcome.Success(data = Unit), actual = userUseCases.upsertUser(user = old))
        assertEquals(expected = Outcome.Success(data = Unit), actual = userUseCases.upsertUser(user = recent))

        val firstPage = userUseCases.getUsers(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = 1).successData()
        assertEquals(expected = listOf(recent), actual = firstPage.unstamped())

        val secondPage = userUseCases.getUsers(
            userUuid = null,
            lastSyncUtc = Instant.UNIX_EPOCH,
            cursorUtc = firstPage.last().receivedAt,
            cursorUuid = firstPage.last().uuid,
            pageSize = 1
        ).successData()
        assertEquals(expected = listOf(old), actual = secondPage.unstamped())
    }

    /** Verifies that when the database fails, its reads and writes report [Outcome.Error] rather than an empty list, a missing user or a refused write. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val userUseCases = dependency.get()
            .useCases
            .userUseCases
        database.get().reset()

        listOf(
            "getUsers" to userUseCases.getUsers(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize),
            "getUser" to userUseCases.getUser(uuid = FakeData.user.uuid),
            "upsertUser" to userUseCases.upsertUser(user = FakeData.user)
        ).forEach { (name, outcome) -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }
}
