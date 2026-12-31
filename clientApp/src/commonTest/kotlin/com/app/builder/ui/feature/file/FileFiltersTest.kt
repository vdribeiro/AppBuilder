package com.app.builder.ui.feature.file

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.file.FileMetadata.Property
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class FileFiltersTest: TestCase() {

    /** A deleted file whose properties all differ from [second]. */
    private val first = FileItem(
        file = FileMetadata(
            uuid = uuid(),
            modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
            deletedAt = Instant.parse(input = "2020-01-02T00:00:00Z"),
            name = "Alpha",
            contentType = "image/jpeg",
            size = 1024L,
            userUuid = uuid(),
        ),
        size = "1.0 KB",
        userName = "Anna",
    )

    /** A deleted file whose properties all differ from [first]. */
    private val second = FileItem(
        file = FileMetadata(
            uuid = uuid(),
            modifiedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
            deletedAt = Instant.parse(input = "2021-01-02T00:00:00Z"),
            name = "Beta",
            contentType = "video/mp4",
            size = 2048L,
            public = true,
            userUuid = uuid(),
        ),
        size = "2.0 KB",
        userName = "Bruno",
    )

    /** Verifies that sorting by each property in descending order gives the reverse of sorting by it in ascending order. */
    @Test
    fun sortsByEveryProperty() = runUnitTest {
        Property.entries.forEach { property ->
            val ascending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = property.name, sortAscending = true, showDeleted = true))
            val descending = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(sortProperty = property.name, sortAscending = false, showDeleted = true))

            assertEquals(expected = ascending.reversed(), actual = descending, message = property.name)
        }
    }

    /** Verifies that an unknown sort property keeps the files in their order. */
    @Test
    fun unknownSortPropertyKeepsTheOrder() = runUnitTest {
        val filtered = listOf(second, first).filtered(actionBarData = ActionBarFile.Data(sortProperty = "UNKNOWN", showDeleted = true))

        assertEquals(expected = listOf(second, first), actual = filtered)
    }

    /** Verifies that a search matching no property of any file, including an unknown property, keeps none of them. */
    @Test
    fun searchMatchingNoPropertyKeepsNothing() = runUnitTest {
        val searchableProperties = Property.entries.map { it.name } + "UNKNOWN"

        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "no match", searchableProperties = searchableProperties, showDeleted = true))

        assertEquals(expected = emptyList(), actual = filtered)
    }

    /** Verifies that a search keeps the files whose searched property contains it, ignoring case. */
    @Test
    fun searchKeepsTheMatchingFiles() = runUnitTest {
        val filtered = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(search = "VIDEO", searchableProperties = listOf(Property.CONTENT_TYPE.name), showDeleted = true))

        assertEquals(expected = listOf(second), actual = filtered)
    }

    /** Verifies that showing only the items of the current user keeps the files of that user, and that every file is kept otherwise. */
    @Test
    fun showMineKeepsTheCurrentUsers() = runUnitTest {
        val mine = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showMine = true, showDeleted = true), userUuid = first.file.userUuid)
        val all = listOf(first, second).filtered(actionBarData = ActionBarFile.Data(showDeleted = true), userUuid = first.file.userUuid)

        assertEquals(expected = listOf(element = first), actual = mine)
        assertEquals(expected = setOf(first, second), actual = all.toSet())
    }

    /** Verifies that a file is converted with its size formatted, or none while its content is not uploaded, and with the name of its owner when the owner is known. */
    @Test
    fun namedFormatsTheSizeAndNamesTheOwner() = runUnitTest {
        val uploaded = FakeData.file.copy(size = 1536L, userUuid = FakeData.adminUser.uuid)
        val unknown = FakeData.file.copy(uuid = uuid(), userUuid = uuid())

        assertEquals(
            expected = listOf(
                FileItem(file = uploaded, size = "1.5 KB", userName = FakeData.adminUser.name),
                FileItem(file = FakeData.file, size = null, userName = FakeData.user.name),
                FileItem(file = unknown, size = null, userName = null),
            ),
            actual = listOf(uploaded, FakeData.file, unknown).named(users = listOf(element = FakeData.user), currentUser = FakeData.adminUser)
        )
    }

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
