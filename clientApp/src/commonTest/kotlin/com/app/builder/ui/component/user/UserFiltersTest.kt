package com.app.builder.ui.component.user

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.Account
import com.app.builder.domain.User
import com.app.builder.domain.User.Property
import com.app.builder.test.TestCase

class UserFiltersTest: TestCase() {

    /** A deleted user whose properties all differ from [second]. */
    private val first = User(
        uuid = uuid(),
        modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2020-01-02T00:00:00Z"),
        name = "Alice",
    )

    /** A deleted user whose properties all differ from [first]. */
    private val second = User(
        uuid = uuid(),
        modifiedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2021-01-02T00:00:00Z"),
        name = "Bob",
    )

    /** The accounts of [first] and [second], with different usernames. */
    private val accounts = mapOf(
        first.uuid to Account(userUuid = first.uuid, username = "alice.account"),
        second.uuid to Account(userUuid = second.uuid, username = "bob.account"),
    )

    /** Verifies that a search in the account property keeps the users whose account username contains it, and that the account is shown on the row only while its property is visible. */
    @Test
    fun searchesAndShowsTheAccount() = runUnitTest {
        val filtered = listOf(first, second).filtered(
            actionBarData = AppFile.ActionBarData(search = "BOB.ACC", searchableProperties = listOf(Property.ACCOUNT.name), showDeleted = true),
            accounts = accounts
        )

        assertEquals(expected = listOf(second), actual = filtered)
        assertEquals(expected = true, actual = second.toUserItem(visibilityProperties = listOf(Property.ACCOUNT.name), selectedUuid = null, account = accounts[second.uuid]).account)
        assertEquals(expected = null, actual = second.toUserItem(visibilityProperties = listOf(Property.NAME.name), selectedUuid = null, account = accounts[second.uuid]).account)
        assertEquals(expected = null, actual = second.toUserItem(visibilityProperties = listOf(Property.ACCOUNT.name), selectedUuid = null, account = null).account)
    }

    /** Verifies that sorting by each property in descending order gives the reverse of sorting by it in ascending order. */
    @Test
    fun sortsByEveryProperty() = runUnitTest {
        Property.entries.forEach { property ->
            val ascending = listOf(first, second).filtered(actionBarData = AppFile.ActionBarData(sortProperty = property.name, sortAscending = true, showDeleted = true), accounts = accounts)
            val descending = listOf(first, second).filtered(actionBarData = AppFile.ActionBarData(sortProperty = property.name, sortAscending = false, showDeleted = true), accounts = accounts)

            assertEquals(expected = ascending.reversed(), actual = descending, message = property.name)
        }
    }

    /** Verifies that an unknown sort property keeps the users in their order. */
    @Test
    fun unknownSortPropertyKeepsTheOrder() = runUnitTest {
        val filtered = listOf(second, first).filtered(actionBarData = AppFile.ActionBarData(sortProperty = "UNKNOWN", showDeleted = true))

        assertEquals(expected = listOf(second, first), actual = filtered)
    }

    /** Verifies that a search matching no property of any user, including an unknown property, keeps none of them. */
    @Test
    fun searchMatchingNoPropertyKeepsNothing() = runUnitTest {
        val searchableProperties = Property.entries.map { it.name } + "UNKNOWN"

        val filtered = listOf(first, second).filtered(actionBarData = AppFile.ActionBarData(search = "no match", searchableProperties = searchableProperties, showDeleted = true))

        assertEquals(expected = emptyList(), actual = filtered)
    }

    /** Verifies that a search keeps the users whose searched property contains it, ignoring case. */
    @Test
    fun searchKeepsTheMatchingUsers() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = AppFile.ActionBarData(search = "BOB", searchableProperties = listOf(Property.NAME.name), showDeleted = true))

        assertEquals(expected = listOf(second), actual = filtered)
    }
}
