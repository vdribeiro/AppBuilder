package com.app.builder.domain.gateway.devicelocation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import com.app.builder.core.security.uuid
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.core.devicelocation.DeviceLocation as DeviceLocationFix

class MappersTest: TestCase() {

    /** Verifies that a device location survives a round trip through its database schema, with and without its optional readings and deletion. */
    @Test
    fun deviceLocationRoundTrip() = runUnitTest {
        assertEquals(expected = FakeData.deviceLocation, actual = FakeData.deviceLocation.toDeviceLocationSchema().toDeviceLocation())

        val partial = FakeData.deviceLocation.copy(deletedAt = FakeData.deviceLocation.modifiedAt, altitude = null, bearing = null, speed = null)
        assertEquals(expected = partial, actual = partial.toDeviceLocationSchema().toDeviceLocation())
    }

    /** Verifies that a fix captured on this device maps to a device location of the given user, keeping its UUID, times and readings. */
    @Test
    fun fixToDeviceLocation() = runUnitTest {
        val fix = DeviceLocationFix(
            uuid = uuid(),
            provider = "gps",
            fixTime = 1_600_000_000_000,
            deviceTime = 1_600_000_001_000,
            latitude = 38.7223,
            longitude = -9.1393,
            altitude = 100.0,
            accuracy = 5.0,
            bearing = null,
            speed = 1.5,
        )

        val deviceLocation = fix.toDeviceLocation(userUuid = FakeData.user.uuid)

        assertEquals(
            expected = FakeData.deviceLocation.copy(
                uuid = fix.uuid,
                modifiedAt = deviceLocation.modifiedAt,
                createdAt = deviceLocation.modifiedAt,
                userUuid = FakeData.user.uuid,
                fixTime = Instant.fromEpochMilliseconds(epochMilliseconds = fix.fixTime),
                deviceTime = Instant.fromEpochMilliseconds(epochMilliseconds = fix.deviceTime),
                bearing = null,
            ),
            actual = deviceLocation
        )
    }
}
