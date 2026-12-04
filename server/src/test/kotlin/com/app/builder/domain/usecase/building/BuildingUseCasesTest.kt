package com.app.builder.domain.usecase.building

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class BuildingUseCasesTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(pushSocket = true) }
    }

    /** Verifies that upserting a building makes it retrievable and triggers a notification for the users that can read buildings. */
    @Test
    fun crudBuildings() = runServerTest {
        val buildingUseCases = dependency.get()
            .useCases
            .buildingUseCases
        val notificationsUseCases = dependency.get()
            .useCases
            .notificationsUseCases
        val lastSyncUtc = now() - 1.days

        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).firstOrNull().orEmpty().isEmpty())
        assertTrue(actual = buildingUseCases.getBuildings(lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().isEmpty())
        assertEquals(expected = Outcome.Success(data = Unit), actual = buildingUseCases.upsertBuilding(building = FakeData.building))
        assertEquals(expected = listOf(element = FakeData.building), actual = buildingUseCases.getBuildings(lastSyncUtc = lastSyncUtc, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped())
        assertTrue(actual = notificationsUseCases.observeNotifications(userUuid = FakeData.adminUser.uuid).firstOrNull().orEmpty().isNotEmpty())
    }

    /** Verifies that fetching a single building returns it, and null for an unknown uuid. */
    @Test
    fun getBuilding() = runServerTest {
        val buildingUseCases = dependency.get()
            .useCases
            .buildingUseCases

        assertEquals(expected = Outcome.Success(data = Unit), actual = buildingUseCases.upsertBuilding(building = FakeData.building))
        assertEquals(expected = FakeData.building, actual = buildingUseCases.getBuilding(uuid = FakeData.building.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = buildingUseCases.getBuilding(uuid = uuid()))
    }

    /** Verifies that when the database fails, its reads and writes report [Outcome.Error] rather than an empty list, a missing building or a refused write. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val buildingUseCases = dependency.get()
            .useCases
            .buildingUseCases
        database.get().reset()

        listOf(
            "getBuildings" to buildingUseCases.getBuildings(lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize),
            "getBuilding" to buildingUseCases.getBuilding(uuid = FakeData.building.uuid),
            "upsertBuilding" to buildingUseCases.upsertBuilding(building = FakeData.building)
        ).forEach { (name, outcome) -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }
}
