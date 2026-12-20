package com.app.builder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import android.content.Context
import android.content.ContextWrapper
import androidx.test.core.app.ApplicationProvider
import com.app.builder.test.TestCase

class KInitializerTest: TestCase() {

    /** Verifies that creating the initializer sets the application context. */
    @Test
    fun initializer() = runUnitTest {
        val context: Context = ApplicationProvider.getApplicationContext()
        applicationContext = ContextWrapper(null)
        val initializer = KInitializer()
        initializer.create(context = context)
        assertEquals(expected = context, actual = applicationContext)
    }

    /** Verifies that [KInitializer] declares no dependencies. */
    @Test
    fun dependencies() = runUnitTest {
        val initializer = KInitializer()
        assertTrue(actual = initializer.dependencies().isEmpty())
    }
}
