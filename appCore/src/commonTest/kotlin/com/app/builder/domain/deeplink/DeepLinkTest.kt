package com.app.builder.domain.deeplink

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.uuid.Uuid
import com.app.builder.domain.EntityType
import com.app.builder.test.TestCase

class DeepLinkTest: TestCase() {

    /** Verifies that a sent deep link becomes the [DeepLink.deepLink] one. */
    @Test
    fun sendSetsThePendingDeepLink() = runUnitTest {
        val deepLink = DeepLink.Entity(entityUuid = Uuid.random(), entityType = EntityType.TASK)

        DeepLink.send(deepLink = deepLink)

        assertEquals(expected = deepLink, actual = DeepLink.deepLink.value)
    }

    /** Verifies that sending a new deep link replaces one not yet consumed. */
    @Test
    fun sendReplacesThePendingDeepLink() = runUnitTest {
        val first = DeepLink.Entity(entityUuid = Uuid.random(), entityType = EntityType.TASK)
        val second = DeepLink.Entity(entityUuid = Uuid.random(), entityType = EntityType.USER)

        DeepLink.send(deepLink = first)
        DeepLink.send(deepLink = second)

        assertEquals(expected = second, actual = DeepLink.deepLink.value)
    }

    /** Verifies that [DeepLink.consume] clears the pending deep link, and keeps one sent after the consumed deep link. */
    @Test
    fun consumeClearsOnlyTheGivenDeepLink() = runUnitTest {
        val first = DeepLink.Entity(entityUuid = Uuid.random(), entityType = EntityType.TASK)
        val second = DeepLink.Entity(entityUuid = Uuid.random(), entityType = EntityType.USER)

        DeepLink.send(deepLink = first)
        DeepLink.consume(deepLink = first)
        assertNull(actual = DeepLink.deepLink.value)

        DeepLink.send(deepLink = second)
        DeepLink.consume(deepLink = first)
        assertEquals(expected = second, actual = DeepLink.deepLink.value)
    }

    /** Verifies that [DeepLink.reset] discards the pending deep link. */
    @Test
    fun resetDiscardsThePendingDeepLink() = runUnitTest {
        DeepLink.send(deepLink = DeepLink.Entity(entityUuid = Uuid.random(), entityType = EntityType.TASK))

        DeepLink.reset()

        assertNull(actual = DeepLink.deepLink.value)
    }
}
