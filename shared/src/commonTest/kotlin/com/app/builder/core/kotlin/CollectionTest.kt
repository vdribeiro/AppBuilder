package com.app.builder.core.kotlin

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.test.TestCase

class CollectionTest: TestCase() {

    /** Verifies toggled adds an absent element at the end, removes the first occurrence of a present one, and adds into an empty list. */
    @Test
    fun toggled() = runUnitTest {
        assertEquals(expected = listOf(1, 2, 3), actual = listOf(1, 2).toggled(element = 3))
        assertEquals(expected = listOf(1), actual = listOf(1, 2).toggled(element = 2))
        assertEquals(expected = listOf(1, 2), actual = listOf(2, 1, 2).toggled(element = 2))
        assertEquals(expected = listOf(1), actual = emptyList<Int>().toggled(element = 1))
    }
}
