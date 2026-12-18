package com.app.builder.domain.gateway.role

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.firstOrNull
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class RoleUseCasesTest: TestCase() {

    /** Verifies that upserting a role makes it observable both individually and in the role list. */
    @Test
    fun crudRole() = runUnitTest {
        val roleUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .roleUseCases

        assertTrue(actual = roleUseCases.observeRoles().firstOrNull().orEmpty().isEmpty())
        roleUseCases.upsertRole(role = FakeData.role)
        assertEquals(expected = listOf(element = FakeData.role), actual = roleUseCases.observeRoles().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.role, actual = roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())
    }

    /** Verifies that the role list includes the deleted roles. */
    @Test
    fun filterRoles() = runUnitTest {
        val roleUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .roleUseCases
        val deletedRole = FakeData.role.copy(uuid = uuid(), deletedAt = now())

        roleUseCases.upsertRole(role = FakeData.role)
        roleUseCases.upsertRole(role = deletedRole)

        assertEquals(expected = setOf(FakeData.role, deletedRole), actual = roleUseCases.observeRoles().firstOrNull().orEmpty().toSet())
    }

    /** Verifies that a role keeps its permissions, with the scope of each action, when it is stored and read back. */
    @Test
    fun rolePermissions() = runUnitTest {
        val roleUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .roleUseCases
        val role = FakeData.role.copy(
            permissions = mapOf(
                PermissionType.BUILDING to mapOf(PermissionAction.READ to PermissionScope.MINE, PermissionAction.CREATE to PermissionScope.ALL),
                PermissionType.PUSH to mapOf(PermissionAction.SEND to PermissionScope.ALL),
            )
        )

        roleUseCases.upsertRole(role = role)

        assertEquals(expected = role.permissions, actual = roleUseCases.observeRole(uuid = role.uuid).firstOrNull()?.permissions)
    }

    /** Verifies that an account without any permission observes the stored roles and saves none. */
    @Test
    fun withoutPermission() = runUnitTest {
        val admin = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.roleUseCases
        val roleUseCases = dependency.get()
            .getUserDependency(account = FakeData.account.copy(permissions = emptyMap()))
            .useCases
            .roleUseCases
        admin.upsertRole(role = FakeData.role)

        roleUseCases.upsertRole(role = FakeData.role.copy(name = "Changed"))
        roleUseCases.upsertRole(role = FakeData.role.copy(uuid = uuid(), name = "Added"))

        assertEquals(expected = listOf(element = FakeData.role), actual = roleUseCases.observeRoles().firstOrNull().orEmpty())
        assertEquals(expected = FakeData.role, actual = roleUseCases.observeRole(uuid = FakeData.role.uuid).firstOrNull())
    }
}
