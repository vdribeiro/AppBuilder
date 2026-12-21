package com.app.builder.ui.feature.equipment

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipment.Equipment.Property
import com.app.builder.test.TestCase

class EquipmentFiltersTest: TestCase() {

    /** A deleted equipment whose properties all differ from [second]. */
    private val first = Equipment(
        uuid = uuid(),
        modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2020-01-02T00:00:00Z"),
        name = "Alpha",
        description = "First description",
        status = Equipment.Status.WORKING,
    )

    /** A deleted equipment whose properties all differ from [first]. */
    private val second = Equipment(
        uuid = uuid(),
        modifiedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2021-01-02T00:00:00Z"),
        name = "Beta",
        description = "Second description",
        status = Equipment.Status.MALFUNCTIONING,
    )

    /** Verifies that sorting by each sortable property in descending order gives the reverse of sorting by it in ascending order. */
    @Test
    fun sortsByEverySortableProperty() = runUnitTest {
        (Property.entries - Property.STATUS).forEach { property ->
            val ascending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = property.name, sortAscending = true, showDeleted = true))
            val descending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = property.name, sortAscending = false, showDeleted = true))

            assertEquals(expected = ascending.reversed(), actual = descending, message = property.name)
        }
    }

    /** Verifies that sorting by the status, which is not sortable, keeps the equipment in their order. */
    @Test
    fun statusSortKeepsTheOrder() = runUnitTest {
        val filtered = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = Property.STATUS.name, showDeleted = true))

        assertEquals(expected = listOf(second, first), actual = filtered)
    }

    /** Verifies that an unknown sort property keeps the equipment in their order. */
    @Test
    fun unknownSortPropertyKeepsTheOrder() = runUnitTest {
        val filtered = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = "UNKNOWN", showDeleted = true))

        assertEquals(expected = listOf(second, first), actual = filtered)
    }

    /** Verifies that a search matching no property of any equipment, including an unknown property, keeps none of them. */
    @Test
    fun searchMatchingNoPropertyKeepsNothing() = runUnitTest {
        val searchableProperties = Property.entries.map { it.name } + "UNKNOWN"

        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "no match", searchableProperties = searchableProperties, showDeleted = true))

        assertEquals(expected = emptyList(), actual = filtered)
    }

    /** Verifies that a search keeps the equipment whose searched property contains it, ignoring case. */
    @Test
    fun searchKeepsTheMatchingEquipment() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "SECOND", searchableProperties = listOf(Property.DESCRIPTION.name), showDeleted = true))

        assertEquals(expected = listOf(second), actual = filtered)
    }

    /** Verifies that showing only the items of the current user keeps the equipments linked to that user, and that every one is kept otherwise. */
    @Test
    fun showMineKeepsTheLinkedOnes() = runUnitTest {
        val mine = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showMine = true, showDeleted = true), mineUuids = setOf(first.uuid))
        val all = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showDeleted = true), mineUuids = setOf(first.uuid))

        assertEquals(expected = listOf(element = first), actual = mine)
        assertEquals(expected = setOf(first, second), actual = all.toSet())
    }
}
