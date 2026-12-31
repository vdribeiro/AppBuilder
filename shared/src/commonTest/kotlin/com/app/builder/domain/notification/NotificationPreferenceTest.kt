package com.app.builder.domain.notification

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import com.app.builder.core.locale.now
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.test.TestCase

class NotificationPreferenceTest: TestCase() {

    /** Verifies a notification preference is stamped with the current time unless one is given. */
    @Test
    fun defaults() = runUnitTest {
        val preference = NotificationPreference(entityType = EntityType.TASK, shown = false)
        assertEquals(expected = now(), actual = preference.modifiedAt)
    }

    /** Verifies a notification preference survives encoding and decoding. */
    @Test
    fun encodeDecode() = runUnitTest {
        val preference = NotificationPreference(entityType = EntityType.TIME_PUNCH, shown = true)
        assertEquals(expected = preference, actual = decode(value = assertNotNull(actual = encode(value = preference))))
    }

    /** Verifies that only the entity types that send entity notifications are shown while the user made no choice. */
    @Test
    fun notificationShownByDefault() = runUnitTest {
        val shown = setOf(
            EntityType.ACCOUNT,
            EntityType.TASK,
            EntityType.FILE,
            EntityType.TIME_PUNCH,
            EntityType.DEVICE_LOCATION,
            EntityType.BUILDING,
            EntityType.EQUIPMENT,
            EntityType.MATERIAL,
            EntityType.BUILDING_EQUIPMENT,
            EntityType.BUILDING_MATERIAL,
            EntityType.BUILDING_USER,
            EntityType.EQUIPMENT_USER
        )
        assertEquals(expected = shown, actual = EntityType.entries.filter { it.notificationShownByDefault }.toSet())
    }
}
