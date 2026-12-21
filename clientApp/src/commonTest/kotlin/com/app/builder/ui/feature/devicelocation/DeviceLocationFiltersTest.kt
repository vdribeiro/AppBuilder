package com.app.builder.ui.feature.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.devicelocation.DeviceLocation.Property
import com.app.builder.test.TestCase

class DeviceLocationFiltersTest: TestCase() {

    /** A deleted device location whose properties all differ from [second]. */
    private val first = NamedDeviceLocation(
        deviceLocation = DeviceLocation(
            uuid = uuid(),
            modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
            deletedAt = Instant.parse(input = "2020-01-02T00:00:00Z"),
            userUuid = uuid(),
            provider = "gps",
            fixTime = Instant.parse(input = "2020-01-03T00:00:00Z"),
            deviceTime = Instant.parse(input = "2020-01-04T00:00:00Z"),
            latitude = 1.0,
            longitude = 2.0,
            altitude = 3.0,
            accuracy = 4.0,
            bearing = 5.0,
            speed = 6.0,
        ),
        userName = "Alice"
    )

    /** A deleted device location whose properties all differ from [first]. */
    private val second = NamedDeviceLocation(
        deviceLocation = DeviceLocation(
            uuid = uuid(),
            modifiedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
            deletedAt = Instant.parse(input = "2021-01-02T00:00:00Z"),
            userUuid = uuid(),
            provider = "network",
            fixTime = Instant.parse(input = "2021-01-03T00:00:00Z"),
            deviceTime = Instant.parse(input = "2021-01-04T00:00:00Z"),
            latitude = 10.0,
            longitude = 20.0,
            altitude = 30.0,
            accuracy = 40.0,
            bearing = 50.0,
            speed = 60.0,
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

    /** Verifies that an unknown sort property keeps the device locations in their order. */
    @Test
    fun unknownSortPropertyKeepsTheOrder() = runUnitTest {
        val filtered = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = "UNKNOWN", showDeleted = true))

        assertEquals(expected = listOf(second, first), actual = filtered)
    }

    /** Verifies that a search matching no property of any device location, including an unknown property, keeps none of them. */
    @Test
    fun searchMatchingNoPropertyKeepsNothing() = runUnitTest {
        val searchableProperties = Property.entries.map { it.name } + "UNKNOWN"

        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "no match", searchableProperties = searchableProperties, showDeleted = true))

        assertEquals(expected = emptyList(), actual = filtered)
    }

    /** Verifies that a search keeps the device locations whose searched property contains it, ignoring case. */
    @Test
    fun searchKeepsTheMatchingDeviceLocations() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "NETWORK", searchableProperties = listOf(Property.PROVIDER.name), showDeleted = true))

        assertEquals(expected = listOf(second), actual = filtered)
    }

    /** Verifies that showing only the items of the current user keeps the device locations of that user, and that every device location is kept otherwise. */
    @Test
    fun showMineKeepsTheCurrentUsers() = runUnitTest {
        val mine = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showMine = true, showDeleted = true), userUuid = first.deviceLocation.userUuid)
        val all = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showDeleted = true), userUuid = first.deviceLocation.userUuid)

        assertEquals(expected = listOf(element = first), actual = mine)
        assertEquals(expected = setOf(first, second), actual = all.toSet())
    }
}
