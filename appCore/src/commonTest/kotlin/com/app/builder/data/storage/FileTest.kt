package com.app.builder.data.storage

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.io.IOException
import io.ktor.utils.io.ByteChannel
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.writeFully
import com.app.builder.core.platform.appCachePath
import com.app.builder.core.platform.appDataPath
import com.app.builder.core.security.hashContent
import com.app.builder.data.serializer.encode
import com.app.builder.test.TestCase

class FileTest: TestCase() {

    /** An ASCII document, so the character count of its unencrypted encoding matches its size in bytes. */
    private val document = TestFile.Document(name = "doc", count = 1)

    /** The path of a content in the cache directory. */
    private val path get() = "$appCachePath/content/source"
    /** The path of the copy of a content. */
    private val copyPath get() = "$appCachePath/content/copy"

    override suspend fun beforeTest() {
        super.beforeTest()
        clearCache()
    }

    /**
     * Reads the whole content at [path].
     *
     * @param path The path of the content.
     * @return The bytes read.
     */
    private suspend fun readBytes(path: String): ByteArray {
        var bytes = byteArrayOf()
        readContent(path = path) { bytes += it }
        return bytes
    }

    /** Verifies that [listFiles] reports a saved file under the data directory with its name and size. */
    @Test
    fun listFilesReportsASavedFile() = runUnitTest {
        assertTrue(actual = TestFile.Plain.save { document })

        val file = assertNotNull(actual = listFiles(path = appDataPath).firstOrNull { it.name == TestFile.Plain.path })

        val content = assertNotNull(actual = encode(serializer = TestFile.Plain.serializer, value = document))
        assertEquals(expected = content.length.toLong(), actual = file.size)
    }

    /** Verifies that [listFiles] no longer reports a file once it has been deleted. */
    @Test
    fun listFilesOmitsADeletedFile() = runUnitTest {
        TestFile.Plain.save { document }

        assertTrue(actual = TestFile.Plain.reset())

        assertTrue(actual = listFiles(path = appDataPath).none { it.name == TestFile.Plain.path })
    }

    /** Verifies that [clearCache] succeeds and leaves the cache directory without files, including the ones in its subdirectories. */
    @Test
    fun clearCacheEmptiesTheCacheDirectory() = runUnitTest {
        assertTrue(actual = writeContent(path = path, content = ByteReadChannel(content = "abc".encodeToByteArray())))

        assertTrue(actual = clearCache())

        assertTrue(actual = listFiles(path = appCachePath).isEmpty())
        assertNull(actual = getContentSize(path = path))
    }

    /** Verifies that [deleteCacheFile] deletes the files listed in the cache directory. */
    @Test
    fun deleteCacheFileDeletesAListedFile() = runUnitTest {
        assertTrue(actual = writeContent(path = path, content = ByteReadChannel(content = "abc".encodeToByteArray())))

        listFiles(path = appCachePath).forEach { assertTrue(actual = deleteCacheFile(path = it.path)) }

        assertTrue(actual = listFiles(path = appCachePath).isEmpty())
    }

    /** Verifies that [deleteCacheFile] refuses a file outside the cache directory, also when its path goes through the cache directory, leaving it in place, and succeeds for a cache file that does not exist. */
    @Test
    fun deleteCacheFileOnlyDeletesInTheCacheDirectory() = runUnitTest {
        assertTrue(actual = TestFile.Plain.save { document })
        val file = assertNotNull(actual = listFiles(path = appDataPath).firstOrNull { it.name == TestFile.Plain.path })

        val root = "/..".repeat(n = appCachePath.count { it == '/' })
        assertFalse(actual = deleteCacheFile(path = file.path))
        assertFalse(actual = deleteCacheFile(path = "$appCachePath$root${file.path}"))
        assertTrue(actual = listFiles(path = appDataPath).any { it.name == TestFile.Plain.path })

        val missing = listFiles(path = appDataPath).first().path.replaceFirst(oldValue = appDataPath, newValue = appCachePath) + ".missing"
        assertTrue(actual = deleteCacheFile(path = missing))
    }

    /** Verifies that [openFile] reports failure for a file that does not exist rather than launching a handler. */
    @Test
    fun openFileFailsForAMissingFile() = runUnitTest {
        assertFalse(actual = openFile(path = "$appDataPath/${TestFile.Plain.path}"))
    }

    /** Verifies that a content larger than one chunk is written, measured, copied and read back unchanged. */
    @Test
    fun writesCopiesAndReads() = runUnitTest {
        val bytes = ByteArray(size = 200_000) { it.toByte() }

        assertTrue(actual = writeContent(path = path, content = ByteReadChannel(content = bytes)))
        assertTrue(actual = copyContent(source = path, destination = copyPath))

        assertEquals(expected = bytes.size.toLong(), actual = getContentSize(path = copyPath))
        assertContentEquals(expected = bytes, actual = readBytes(path = copyPath))
    }

    /** Verifies that a content that fails before its end is not saved, and leaves the previous content in place. */
    @Test
    fun interruptedWriteKeepsThePreviousContent() = runUnitTest {
        assertTrue(actual = writeContent(path = path, content = ByteReadChannel(content = "abc".encodeToByteArray())))
        val interrupted = ByteChannel(autoFlush = true)
        interrupted.writeFully(value = "partial".encodeToByteArray())
        interrupted.cancel(cause = IOException("Connection lost"))

        assertFalse(actual = writeContent(path = path, content = interrupted))

        assertContentEquals(expected = "abc".encodeToByteArray(), actual = readBytes(path = path))
        assertEquals(expected = 1, actual = listFiles(path = appCachePath).size)
    }

    /** Verifies that a deleted content has no size, hash or copy, that reading it fails, and that deleting it again succeeds. */
    @Test
    fun missingContent() = runUnitTest {
        writeContent(path = path, content = ByteReadChannel(content = "abc".encodeToByteArray()))
        assertTrue(actual = deleteContent(path = path))

        assertNull(actual = getContentSize(path = path))
        assertNull(actual = hashContent(path = path))
        assertFalse(actual = copyContent(source = path, destination = copyPath))
        assertFailsWith<Throwable> { readContent(path = path) {} }
        assertTrue(actual = deleteContent(path = path))
    }

    /** Verifies that [hashContent] is the SHA-256 of the content. */
    @Test
    fun hashesTheContent() = runUnitTest {
        writeContent(path = path, content = ByteReadChannel(content = "abc".encodeToByteArray()))

        assertEquals(expected = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", actual = hashContent(path = path))
    }

    /** Verifies that media and documents are openable whatever the case of their extension, and that a program, a name hiding one, a web page, a document with macros and a name without an extension are not. */
    @Test
    fun onlyKnownTypesAreOpenable() = runUnitTest {
        listOf("Boiler.jpg", "Lift.MP4", "/cache/files/Safety plan.v2.pdf").forEach { assertTrue(actual = isOpenable(name = it), message = it) }
        listOf("setup.exe", "Plan.pdf.exe", "Plan.pdf.", "page.html", "Budget.xlsm", "pdf", "").forEach { assertFalse(actual = isOpenable(name = it), message = it) }
    }

    /** Verifies that [openFile] refuses an existing file that is not openable. */
    @Test
    fun openFileRefusesOtherTypes() = runUnitTest {
        val path = "$appCachePath/content/program.unknown"
        assertTrue(actual = writeContent(path = path, content = ByteReadChannel(content = "abc".encodeToByteArray())))

        assertFalse(actual = openFile(path = path))

        deleteContent(path = path)
    }
}
