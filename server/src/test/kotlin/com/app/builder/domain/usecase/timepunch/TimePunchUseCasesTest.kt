package com.app.builder.domain.usecase.timepunch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.update
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.TimePunchTable
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class TimePunchUseCasesTest: TestCase() {

    /** Verifies that upserting a time punch makes it retrievable. */
    @Test
    fun crudTimePunches() = runServerTest {
        val timePunchUseCases = dependency.get()
            .useCases
            .timePunchUseCases
        val lastSyncUtc = now() - 1.days

        assertTrue(actual = timePunchUseCases.getTimePunches(userUuid = null, lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty())
        assertEquals(expected = Outcome.Success(data = Unit), actual = timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch))
        assertEquals(
            expected = listOf(element = FakeData.timePunch),
            actual = timePunchUseCases.getTimePunches(userUuid = null, lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped()
        )
    }

    /** Verifies that listing the time punches of a user leaves out the time punches of every other user. */
    @Test
    fun getTimePunchesOfUser() = runServerTest {
        val timePunchUseCases = dependency.get()
            .useCases
            .timePunchUseCases
        val adminTimePunch = FakeData.timePunch.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)

        assertEquals(expected = Outcome.Success(data = Unit), actual = timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch))
        assertEquals(expected = Outcome.Success(data = Unit), actual = timePunchUseCases.upsertTimePunch(timePunch = adminTimePunch))

        assertEquals(
            expected = listOf(element = adminTimePunch),
            actual = timePunchUseCases.getTimePunches(userUuid = FakeData.adminUser.uuid, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped()
        )
        assertEquals(
            expected = 2,
            actual = timePunchUseCases.getTimePunches(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().size
        )
    }

    /** Verifies that fetching a single time punch returns it, its device location UUID included, and not found for an unknown UUID. */
    @Test
    fun getTimePunch() = runServerTest {
        val timePunchUseCases = dependency.get()
            .useCases
            .timePunchUseCases
        val timePunch = FakeData.timePunch.copy(deviceLocationUuid = uuid())

        assertEquals(expected = Outcome.Success(data = Unit), actual = timePunchUseCases.upsertTimePunch(timePunch = timePunch))
        assertEquals(expected = timePunch, actual = timePunchUseCases.getTimePunch(uuid = timePunch.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = timePunchUseCases.getTimePunch(uuid = uuid()))
    }

    /** Verifies that when the database fails, its reads and writes report [Outcome.Error] rather than an empty list, a missing time punch or a refused write. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val timePunchUseCases = dependency.get()
            .useCases
            .timePunchUseCases
        database.get().reset()

        listOf(
            "getTimePunches" to timePunchUseCases.getTimePunches(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize),
            "getTimePunch" to timePunchUseCases.getTimePunch(uuid = FakeData.timePunch.uuid),
            "upsertTimePunch" to timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch)
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }

    /** Verifies that a stored time punch with an unknown source is left out of the time punch list and reported as not found. */
    @Test
    fun unknownStoredSourceIsSkipped() = runServerTest {
        val timePunchUseCases = dependency.get()
            .useCases
            .timePunchUseCases
        assertEquals(expected = Outcome.Success(data = Unit), actual = timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch))

        database.get().safeTransaction {
            TimePunchTable.update(where = { TimePunchTable.uuid eq FakeData.timePunch.uuid }) { it[TimePunchTable.punchSource] = "UNKNOWN" }
        }.getOrThrow()

        assertEquals(expected = Outcome.NotFound, actual = timePunchUseCases.getTimePunch(uuid = FakeData.timePunch.uuid))
        assertTrue(actual = timePunchUseCases.getTimePunches(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty())
    }
}
