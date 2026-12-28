package com.app.builder.core.security

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import com.app.builder.test.TestCase

class ConstantTimeTest: TestCase() {

    /** Verifies contentEqualsInConstantTime accepts equal strings and rejects strings differing in content or length. */
    @Test
    fun contentEqualsInConstantTime() = runUnitTest {
        assertTrue(actual = "secret".contentEqualsInConstantTime(other = "secret"))
        assertTrue(actual = "".contentEqualsInConstantTime(other = ""))
        assertFalse(actual = "secret".contentEqualsInConstantTime(other = "secreT"))
        assertFalse(actual = "secret".contentEqualsInConstantTime(other = "secrets"))
    }
}
