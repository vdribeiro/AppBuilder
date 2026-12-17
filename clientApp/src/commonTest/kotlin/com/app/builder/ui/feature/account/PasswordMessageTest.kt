package com.app.builder.ui.feature.account

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.domain.authentication.PasswordFailure
import com.app.builder.domain.gateway.authentication.PasswordResult
import com.app.builder.test.TestCase

class PasswordMessageTest: TestCase() {

    /** Verifies that a password that was set and a request that failed for another reason map to the fallback message without arguments. */
    @Test
    fun fallback() = runUnitTest {
        assertEquals(expected = "fallback" to emptyList<String>(), actual = PasswordResult.Success(data = Unit).toMessage(fallback = "fallback"))
        assertEquals(expected = "fallback" to emptyList<String>(), actual = PasswordResult.Failed.toMessage(fallback = "fallback"))
    }

    /** Verifies that an ended session maps to the session ended message without arguments. */
    @Test
    fun sessionEnded() = runUnitTest {
        assertEquals(expected = "password_session_ended" to emptyList<String>(), actual = PasswordResult.SessionEnded.toMessage(fallback = "fallback"))
    }

    /** Verifies that a password refused as too short maps to the too short message with the minimum length. */
    @Test
    fun tooShort() = runUnitTest {
        val result = PasswordResult.Refused(failure = PasswordFailure.TooShort(minLength = 8))

        assertEquals(expected = "password_too_short" to listOf("8"), actual = result.toMessage(fallback = "fallback"))
    }

    /** Verifies that a password refused as too long maps to the too long message without arguments. */
    @Test
    fun tooLong() = runUnitTest {
        val result = PasswordResult.Refused(failure = PasswordFailure.TooLong)

        assertEquals(expected = "password_too_long" to emptyList<String>(), actual = result.toMessage(fallback = "fallback"))
    }

    /** Verifies that a wrong password maps to the wrong password message with the attempts left, when there is not exactly one. */
    @Test
    fun wrongPassword() = runUnitTest {
        listOf(2, 0).forEach { remainingAttempts ->
            val result = PasswordResult.Refused(failure = PasswordFailure.WrongPassword(remainingAttempts = remainingAttempts))

            assertEquals(expected = "password_wrong" to listOf(remainingAttempts.toString()), actual = result.toMessage(fallback = "fallback"))
        }
    }

    /** Verifies that a wrong password with one attempt left maps to the last attempt message without arguments. */
    @Test
    fun wrongPasswordLastAttempt() = runUnitTest {
        val result = PasswordResult.Refused(failure = PasswordFailure.WrongPassword(remainingAttempts = 1))

        assertEquals(expected = "password_wrong_last" to emptyList<String>(), actual = result.toMessage(fallback = "fallback"))
    }
}
