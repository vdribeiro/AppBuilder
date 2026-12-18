package com.app.builder.domain.gateway.timepunch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class TimePunchUseCasesTest: TestCase() {

    /** Verifies that upserting a time punch makes it observable both individually and in the time punch list. */
    @Test
    fun crudTimePunch() = runUnitTest {
        val timePunchUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .timePunchUseCases

        assertTrue(actual = timePunchUseCases.observeTimePunches().firstOrNull().orEmpty().isEmpty())
        timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch)
        assertEquals(expected = listOf(element = FakeData.timePunch), actual = timePunchUseCases.observeTimePunches().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.timePunch, actual = timePunchUseCases.observeTimePunch(uuid = FakeData.timePunch.uuid).firstOrNull())
    }

    /** Verifies that the time punch list includes the deleted timePunches. */
    @Test
    fun filterTimePunches() = runUnitTest {
        val timePunchUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .timePunchUseCases
        val deletedTimePunch = FakeData.timePunch.copy(uuid = uuid(), deletedAt = now())

        timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch)
        timePunchUseCases.upsertTimePunch(timePunch = deletedTimePunch)

        assertEquals(expected = setOf(FakeData.timePunch, deletedTimePunch), actual = timePunchUseCases.observeTimePunches().firstOrNull().orEmpty().toSet())
    }

    /** Verifies that a user granted to read and create its own time punches creates its own time punch, but can't change it, delete it or create one for another user. */
    @Test
    fun ownRowsCreate() = runUnitTest {
        val account = FakeData.account.copy(
            permissions = mapOf(PermissionType.TIME_PUNCH to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.MINE))
        )
        val timePunchUseCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
            .timePunchUseCases

        timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch)
        timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch.copy(source = TimePunch.Source.NFC))
        timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch.copy(deletedAt = now()))
        timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid))

        assertEquals(expected = listOf(element = FakeData.timePunch), actual = timePunchUseCases.observeTimePunches().firstOrNull().orEmpty())
    }

    /** Verifies that a user granted to edit and delete its own time punches changes and deletes its own time punch, and not the one of another user. */
    @Test
    fun ownRowsEditAndDelete() = runUnitTest {
        val adminTimePunch = FakeData.timePunch.copy(uuid = uuid(), userUuid = FakeData.adminUser.uuid)
        val admin = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.timePunchUseCases
        listOf(FakeData.timePunch, adminTimePunch).forEach { admin.upsertTimePunch(timePunch = it) }
        val account = FakeData.account.copy(
            permissions = mapOf(
                PermissionType.TIME_PUNCH to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.EDIT to PermissionScope.MINE, PermissionAction.DELETE to PermissionScope.MINE)
            )
        )
        val timePunchUseCases = dependency.get().getUserDependency(account = account).useCases.timePunchUseCases

        timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch.copy(source = TimePunch.Source.NFC))
        timePunchUseCases.upsertTimePunch(timePunch = adminTimePunch.copy(source = TimePunch.Source.NFC))
        assertEquals(expected = TimePunch.Source.NFC, actual = timePunchUseCases.observeTimePunch(uuid = FakeData.timePunch.uuid).firstOrNull()?.source)
        assertEquals(expected = adminTimePunch, actual = timePunchUseCases.observeTimePunch(uuid = adminTimePunch.uuid).firstOrNull())

        val deletedAt = now()
        timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch.copy(deletedAt = deletedAt))
        timePunchUseCases.upsertTimePunch(timePunch = adminTimePunch.copy(deletedAt = deletedAt))
        timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch.copy(uuid = uuid()))
        assertEquals(expected = deletedAt, actual = timePunchUseCases.observeTimePunch(uuid = FakeData.timePunch.uuid).firstOrNull()?.deletedAt)
        assertEquals(expected = adminTimePunch, actual = timePunchUseCases.observeTimePunch(uuid = adminTimePunch.uuid).firstOrNull())
        assertEquals(expected = 2, actual = timePunchUseCases.observeTimePunches().firstOrNull().orEmpty().size)
    }

    /** Verifies that a user without any time punch permission creates no time punch and observes none. */
    @Test
    fun withoutPermission() = runUnitTest {
        val admin = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.timePunchUseCases
        val timePunchUseCases = dependency.get()
            .getUserDependency(account = FakeData.account)
            .useCases
            .timePunchUseCases

        timePunchUseCases.upsertTimePunch(timePunch = FakeData.timePunch)
        assertTrue(actual = admin.observeTimePunches().firstOrNull().orEmpty().isEmpty())

        admin.upsertTimePunch(timePunch = FakeData.timePunch)
        assertTrue(actual = timePunchUseCases.observeTimePunches().firstOrNull().orEmpty().isEmpty())
        assertNull(actual = timePunchUseCases.observeTimePunch(uuid = FakeData.timePunch.uuid).firstOrNull())
    }
}
