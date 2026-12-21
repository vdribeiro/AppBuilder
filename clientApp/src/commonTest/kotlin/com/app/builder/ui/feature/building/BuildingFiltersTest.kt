package com.app.builder.ui.feature.building

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.building.Building
import com.app.builder.domain.building.Building.Property
import com.app.builder.test.TestCase

class BuildingFiltersTest: TestCase() {

    /** A deleted building whose properties all differ from [second]. */
    private val first = Building(
        uuid = uuid(),
        modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2020-01-02T00:00:00Z"),
        name = "Alpha",
        description = "First description",
        address = "First address",
        latitude = 1.0,
        longitude = 2.0,
    )

    /** A deleted building whose properties all differ from [first]. */
    private val second = Building(
        uuid = uuid(),
        modifiedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2021-01-02T00:00:00Z"),
        name = "Beta",
        description = "Second description",
        address = "Second address",
        latitude = 10.0,
        longitude = 20.0,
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

    /** Verifies that an unknown sort property keeps the buildings in their order. */
    @Test
    fun unknownSortPropertyKeepsTheOrder() = runUnitTest {
        val filtered = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = "UNKNOWN", showDeleted = true))

        assertEquals(expected = listOf(second, first), actual = filtered)
    }

    /** Verifies that a search matching no property of any building, including an unknown property, keeps none of them. */
    @Test
    fun searchMatchingNoPropertyKeepsNothing() = runUnitTest {
        val searchableProperties = Property.entries.map { it.name } + "UNKNOWN"

        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "no match", searchableProperties = searchableProperties, showDeleted = true))

        assertEquals(expected = emptyList(), actual = filtered)
    }

    /** Verifies that a search keeps the buildings whose searched property contains it, ignoring case. */
    @Test
    fun searchKeepsTheMatchingBuildings() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "SECOND", searchableProperties = listOf(Property.ADDRESS.name), showDeleted = true))

        assertEquals(expected = listOf(second), actual = filtered)
    }

    /** Verifies that showing only the items of the current user keeps the buildings linked to that user, and that every one is kept otherwise. */
    @Test
    fun showMineKeepsTheLinkedOnes() = runUnitTest {
        val mine = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showMine = true, showDeleted = true), mineUuids = setOf(first.uuid))
        val all = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showDeleted = true), mineUuids = setOf(first.uuid))

        assertEquals(expected = listOf(element = first), actual = mine)
        assertEquals(expected = setOf(first, second), actual = all.toSet())
    }
}
