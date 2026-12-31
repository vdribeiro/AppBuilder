package com.app.builder.domain.file

import kotlin.test.Test
import kotlin.test.assertEquals
import com.app.builder.test.TestCase

class FileSizeTest: TestCase() {

    /** Verifies that a size is formatted in the largest unit that keeps it readable, with one decimal, and stays in the largest unit beyond it. */
    @Test
    fun readableSize() = runUnitTest {
        assertEquals(expected = "0.0 B", actual = 0L.toReadableSize())
        assertEquals(expected = "1023.0 B", actual = 1023L.toReadableSize())
        assertEquals(expected = "1.0 KB", actual = 1024L.toReadableSize())
        assertEquals(expected = "1.5 KB", actual = 1536L.toReadableSize())
        assertEquals(expected = "2.0 MB", actual = (2L * 1024 * 1024).toReadableSize())
        assertEquals(expected = "2048.0 GB", actual = (2048L * 1024 * 1024 * 1024).toReadableSize())
    }
}
