package com.app.builder.domain.file

import kotlin.test.Test
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.ktor.utils.io.ByteReadChannel
import com.app.builder.core.security.uuid
import com.app.builder.test.TestCase

class NoOpFileStorageTest: TestCase() {

    /** Verifies that writing stores nothing and reading finds nothing, so deleting leaves no content. */
    @Test
    fun storesNothing() = runServerTest {
        val uuid = uuid()
        assertNull(actual = NoOpFileStorage.write(uuid = uuid, content = ByteReadChannel(text = "content")))
        assertNull(actual = NoOpFileStorage.read(uuid = uuid))
        assertTrue(actual = NoOpFileStorage.delete(uuid = uuid))
    }
}
