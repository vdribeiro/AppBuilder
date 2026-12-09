package com.app.builder.ui.component.account

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.Account
import com.app.builder.domain.Account.Property
import com.app.builder.test.TestCase

class AccountFiltersTest: TestCase() {

    /** A disabled account whose properties all differ from [second]. */
    private val first = Account(
        userUuid = uuid(),
        modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2020-01-02T00:00:00Z"),
        username = "alice",
    )

    /** A disabled account whose properties all differ from [first]. */
    private val second = Account(
        userUuid = uuid(),
        modifiedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2021-01-02T00:00:00Z"),
        username = "bob",
    )

    /** Verifies that sorting by each property in descending order gives the reverse of sorting by it in ascending order. */
    @Test
    fun sortsByEveryProperty() = runUnitTest {
        Property.entries.forEach { property ->
            val ascending = listOf(first, second).filtered(actionBarData = AppFile.ActionBarData(sortProperty = property.name, sortAscending = true, showDeleted = true))
            val descending = listOf(first, second).filtered(actionBarData = AppFile.ActionBarData(sortProperty = property.name, sortAscending = false, showDeleted = true))

            assertEquals(expected = ascending.reversed(), actual = descending, message = property.name)
        }
    }

    /** Verifies that disabled accounts are left out unless they are shown. */
    @Test
    fun disabledAccountsAreHiddenByDefault() = runUnitTest {
        val active = first.copy(deletedAt = null)

        val filtered = listOf(active, second).filtered(actionBarData = AppFile.ActionBarData(sortProperty = Property.USERNAME.name))

        assertEquals(expected = listOf(active), actual = filtered)
    }

    /** Verifies that a search keeps the accounts whose searched property contains it, ignoring case. */
    @Test
    fun searchKeepsTheMatchingAccounts() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = AppFile.ActionBarData(search = "BOB", searchableProperties = listOf(Property.USERNAME.name), showDeleted = true))

        assertEquals(expected = listOf(second), actual = filtered)
    }
}
