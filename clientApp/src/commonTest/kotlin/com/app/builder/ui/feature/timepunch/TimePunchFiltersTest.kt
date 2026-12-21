package com.app.builder.ui.feature.timepunch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.timepunch.TimePunch.Property
import com.app.builder.test.TestCase

class TimePunchFiltersTest: TestCase() {

    /** A deleted time punch whose properties all differ from [second]. */
    private val first = TimePunchItem(
        timePunch = TimePunch(
            uuid = uuid(),
            modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
            deletedAt = Instant.parse(input = "2020-01-02T00:00:00Z"),
            userUuid = uuid(),
            time = Instant.parse(input = "2020-01-03T00:00:00Z"),
            source = TimePunch.Source.MANUAL,
            deviceLocationUuid = uuid(),
            warning = TimePunch.Warning.UNREGISTERED,
        ),
        userName = "Alice"
    )

    /** A deleted time punch whose properties all differ from [first]. */
    private val second = TimePunchItem(
        timePunch = TimePunch(
            uuid = uuid(),
            modifiedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
            deletedAt = Instant.parse(input = "2021-01-02T00:00:00Z"),
            userUuid = uuid(),
            time = Instant.parse(input = "2021-01-03T00:00:00Z"),
            source = TimePunch.Source.NFC,
            deviceLocationUuid = uuid(),
            warning = TimePunch.Warning.OUT_OF_PLACE,
        ),
        userName = "Bob"
    )

    /** Verifies that sorting by each property in descending order gives the reverse of sorting by it in ascending order. */
    @Test
    fun sortsByEveryProperty() = runUnitTest {
        Property.entries.forEach { property ->
            val ascending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = property.name, sortAscending = true, showDeleted = true))
            val descending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = property.name, sortAscending = false, showDeleted = true))

            assertEquals(expected = ascending.reversed(), actual = descending, message = property.name)
        }
    }

    /** Verifies that an unknown sort property keeps the time punches in their order. */
    @Test
    fun unknownSortPropertyKeepsTheOrder() = runUnitTest {
        val filtered = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = "UNKNOWN", showDeleted = true))

        assertEquals(expected = listOf(second, first), actual = filtered)
    }

    /** Verifies that a search matching no property of any time punch, including an unknown property, keeps none of them. */
    @Test
    fun searchMatchingNoPropertyKeepsNothing() = runUnitTest {
        val searchableProperties = Property.entries.map { it.name } + "UNKNOWN"

        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "no match", searchableProperties = searchableProperties, showDeleted = true))

        assertEquals(expected = emptyList(), actual = filtered)
    }

    /** Verifies that a search keeps the time punches whose searched property contains it, ignoring case. */
    @Test
    fun searchKeepsTheMatchingTimePunches() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "NFC", searchableProperties = listOf(Property.SOURCE.name), showDeleted = true))

        assertEquals(expected = listOf(second), actual = filtered)
    }

    /** Verifies that showing only the items of the current user keeps the time punches of that user, and that every time punch is kept otherwise. */
    @Test
    fun showMineKeepsTheCurrentUsers() = runUnitTest {
        val mine = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showMine = true, showDeleted = true), userUuid = first.timePunch.userUuid)
        val all = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showDeleted = true), userUuid = first.timePunch.userUuid)

        assertEquals(expected = listOf(element = first), actual = mine)
        assertEquals(expected = setOf(first, second), actual = all.toSet())
    }
}
