package com.app.builder.ui.navigation.devicefiles

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.ktor.utils.io.ByteReadChannel
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.platform.appCachePath
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppDirectory
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.data.storage.saveText
import com.app.builder.data.storage.writeContent
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.list.DeviceFileKind
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore

class DeviceFilesScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** Verifies that a file written by the application is listed with a readable size once the screen refreshes. */
    @Test
    fun listFiles() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        AppFile.taskPreferences.save { ActionBarFile.Data(search = "query") }

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticationUseCases) }
        val store = store { DeviceFilesScreenStore(state = DeviceFilesScreenState()) }

        setUI { DeviceFilesScreen(sessionStore = sessionStore, store = store) }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()

        waitUntil { store.state.files.any { it.name == AppFile.taskPreferences.path } }
        val file = store.state.files.first { it.name == AppFile.taskPreferences.path }
        val size = assertNotNull(actual = file.size)
        assertTrue(actual = Regex(pattern = """^\d+\.\d B$""").matches(input = size), message = size)
    }

    /** Verifies that a file of more than a kilobyte is listed with its size in kilobytes. */
    @Test
    fun listLargeFileInKilobytes() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        AppFile.taskPreferences.save { ActionBarFile.Data(search = "q".repeat(n = 2_048)) }

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticationUseCases) }
        val store = store { DeviceFilesScreenStore(state = DeviceFilesScreenState()) }

        setUI { DeviceFilesScreen(sessionStore = sessionStore, store = store) }

        waitUntil { store.state.files.any { it.name == AppFile.taskPreferences.path } }
        val size = assertNotNull(actual = store.state.files.first { it.name == AppFile.taskPreferences.path }.size)
        assertTrue(actual = Regex(pattern = """^\d+\.\d KB$""").matches(input = size), message = size)
    }

    /** Verifies that a system file is not opened, and that the refusal is reported to the user. */
    @Test
    fun openSystemFileIsRefused() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        AppFile.taskPreferences.save { ActionBarFile.Data(search = "query") }

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticationUseCases) }
        val store = store { DeviceFilesScreenStore(state = DeviceFilesScreenState()) }

        setUI { DeviceFilesScreen(sessionStore = sessionStore, store = store) }

        waitUntil { store.state.files.any { it.name == AppFile.taskPreferences.path } }
        val file = store.state.files.first { it.name == AppFile.taskPreferences.path }

        store.send(action = DeviceFilesScreenAction.OpenFile(path = file.path))
        waitUntil { store.state.message != null }

        assertEquals(expected = "device_file_unable_to_open", actual = store.state.message)
    }

    /** Verifies that failing to open a file reports it to the user, and that the report can be dismissed. */
    @Test
    fun openMissingFile() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticationUseCases) }
        val store = store { DeviceFilesScreenStore(state = DeviceFilesScreenState()) }

        setUI { DeviceFilesScreen(sessionStore = sessionStore, store = store) }
        assertNull(actual = store.state.message)

        store.send(action = DeviceFilesScreenAction.OpenFile(path = "${FakeData.task.uuid}.missing"))
        waitUntil { store.state.message != null }

        assertEquals(expected = "device_file_unable_to_open", actual = store.state.message)
        onNodeWithText(text = "device_file_unable_to_open").assertIsDisplayed()

        store.send(action = DeviceFilesScreenAction.DismissMessage)
        waitForIdle()

        assertNull(actual = store.state.message)
        onNodeWithText(text = "device_file_unable_to_open").assertDoesNotExist()
    }

    /** Verifies that a photo of the camera is listed as a cache file, a file waiting to be uploaded as a file, and a file a library keeps in the cache directory or a file of the data directory as a system file, and that the first two are deleted once confirmed. */
    @Test
    fun filesAreListedByKindAndDeleted() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        val cachePath = "$appCachePath/photo_${uuid()}.jpg"
        val libraryPath = "$appCachePath/journal_${uuid()}"
        val uploadPath = "${AppDirectory.uploads}/${uuid()}"
        AppFile.taskPreferences.save { ActionBarFile.Data(search = "query") }
        assertTrue(actual = saveText(path = cachePath, content = "cache"))
        assertTrue(actual = saveText(path = libraryPath, content = "library"))
        // Creates the uploads directory, which saving a text does not
        assertTrue(actual = writeContent(path = uploadPath, content = ByteReadChannel(content = "upload".encodeToByteArray())))
        assertTrue(actual = saveText(path = uploadPath, content = "upload"))

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticationUseCases) }
        val store = store { DeviceFilesScreenStore(state = DeviceFilesScreenState()) }

        setUI { DeviceFilesScreen(sessionStore = sessionStore, store = store) }
        waitUntil { store.state.files.any { it.path == cachePath } && store.state.files.any { it.path == uploadPath } }

        assertEquals(expected = DeviceFileKind.CACHE, actual = store.state.files.first { it.path == cachePath }.kind)
        assertEquals(expected = DeviceFileKind.FILE, actual = store.state.files.first { it.path == uploadPath }.kind)
        assertEquals(expected = DeviceFileKind.SYSTEM, actual = store.state.files.first { it.path == libraryPath }.kind)
        assertEquals(expected = DeviceFileKind.SYSTEM, actual = store.state.files.first { it.name == AppFile.taskPreferences.path }.kind)
        assertEquals(expected = store.state.files.size, actual = store.state.files.map { it.path }.toSet().size)

        listOf(cachePath, uploadPath).forEach { path ->
            store.send(action = DeviceFilesScreenAction.ChangeDeleting(file = store.state.files.first { it.path == path }))
            waitUntil { store.state.deleting?.path == path }
            store.send(action = DeviceFilesScreenAction.DeleteFile)
            waitUntil { store.state.deleting == null && store.state.files.none { it.path == path } }
            assertNull(actual = store.state.message)
        }
    }

    /** Verifies that deleting asks for confirmation, that canceling keeps the file, and that a system file is not deleted and reported to the user. */
    @Test
    fun deleteAsksForConfirmationAndRefusesSystemFiles() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        AppFile.taskPreferences.save { ActionBarFile.Data(search = "query") }

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticationUseCases) }
        val store = store { DeviceFilesScreenStore(state = DeviceFilesScreenState()) }

        setUI { DeviceFilesScreen(sessionStore = sessionStore, store = store) }
        waitUntil { store.state.files.any { it.name == AppFile.taskPreferences.path } }
        val file = store.state.files.first { it.name == AppFile.taskPreferences.path }

        store.send(action = DeviceFilesScreenAction.ChangeDeleting(file = file))
        waitUntil { store.state.deleting == file }
        onNodeWithTag(testTag = "device_file_delete_dialog").assertIsDisplayed()

        onNodeWithText(text = "device_file_delete_dialog_cancel").performClick()
        waitUntil { store.state.deleting == null }
        onNodeWithTag(testTag = "device_file_delete_dialog").assertDoesNotExist()

        store.send(action = DeviceFilesScreenAction.ChangeDeleting(file = file))
        waitUntil { store.state.deleting == file }
        onNodeWithText(text = "device_file_delete_dialog_confirm").performClick()
        waitUntil { store.state.message != null }

        assertEquals(expected = "device_file_unable_to_delete", actual = store.state.message)
        assertNull(actual = store.state.deleting)
        store.send(action = DeviceFilesScreenAction.Refresh)
        waitForIdle()
        assertTrue(actual = store.state.files.any { it.name == AppFile.taskPreferences.path })
    }
}
