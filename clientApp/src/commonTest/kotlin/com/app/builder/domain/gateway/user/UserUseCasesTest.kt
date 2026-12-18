package com.app.builder.domain.gateway.user

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.locale.now
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class UserUseCasesTest: TestCase() {

    /** Verifies that upserting a user makes it observable both individually and in the user list. */
    @Test
    fun crudUser() = runUnitTest {
        val userUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .userUseCases

        assertTrue(actual = userUseCases.observeUsers().firstOrNull().orEmpty().isEmpty())
        userUseCases.upsertUser(user = FakeData.adminUser)
        assertEquals(expected = listOf(element = FakeData.adminUser), actual = userUseCases.observeUsers().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.adminUser, actual = userUseCases.observeUser(uuid = FakeData.adminUser.uuid).firstOrNull())
    }

    /** Verifies that an account granted only to create users creates a user and changes neither that stored user nor its deleted state. */
    @Test
    fun createOnlyDoesNotEditStoredUsers() = runUnitTest {
        val userUseCases = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = mapOf(PermissionType.USER to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.CREATE to PermissionScope.ALL))))
            .useCases
            .userUseCases

        userUseCases.upsertUser(user = FakeData.adminUser)
        userUseCases.upsertUser(user = FakeData.adminUser.copy(name = "Renamed", modifiedAt = now()))
        userUseCases.upsertUser(user = FakeData.adminUser.copy(modifiedAt = now(), deletedAt = now()))

        assertEquals(expected = FakeData.adminUser, actual = userUseCases.observeUser(uuid = FakeData.adminUser.uuid).firstOrNull())
    }
}
