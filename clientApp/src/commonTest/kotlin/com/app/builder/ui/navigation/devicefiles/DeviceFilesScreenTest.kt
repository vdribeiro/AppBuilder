package com.app.builder.ui.navigation.devicefiles

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.DeviceFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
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

        waitUntil { store.state.systemFiles.any { it.name == AppFile.taskPreferences.path } }
        val file = store.state.systemFiles.first { it.name == AppFile.taskPreferences.path }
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

        waitUntil { store.state.systemFiles.any { it.name == AppFile.taskPreferences.path } }
        val size = assertNotNull(actual = store.state.systemFiles.first { it.name == AppFile.taskPreferences.path }.size)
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

        waitUntil { store.state.systemFiles.any { it.name == AppFile.taskPreferences.path } }
        val file = store.state.systemFiles.first { it.name == AppFile.taskPreferences.path }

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

    /** Verifies that the files tab is shown first without the system files, and that the system tab lists them without delete buttons. */
    @Test
    fun systemFilesAreListedInTheirOwnTab() = runUITest {
        val authenticationUseCases = dependency.get()
            .userGraph
            .useCases
            .authenticationUseCases
        AppFile.taskPreferences.save { ActionBarFile.Data(search = "query") }

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticationUseCases) }
        val store = store { DeviceFilesScreenStore(state = DeviceFilesScreenState()) }

        setUI { DeviceFilesScreen(sessionStore = sessionStore, store = store) }
        waitUntil { store.state.systemFiles.any { it.name == AppFile.taskPreferences.path } }

        assertEquals(expected = DeviceFilesTab.FILES, actual = store.state.tab)
        assertTrue(actual = store.state.files.none { it.name == AppFile.taskPreferences.path })
        onNodeWithText(text = AppFile.taskPreferences.path).assertDoesNotExist()

        onNodeWithText(text = "device_file_tab_system").performClick()
        waitUntil { store.state.tab == DeviceFilesTab.SYSTEM }

        onNodeWithTag(testTag = "file_item_0").assertIsDisplayed()
        onNodeWithTag(testTag = "file_delete_0").assertDoesNotExist()
    }

    /** Verifies that deleting asks for confirmation, that canceling keeps the file, and that a file outside the cache directory is not deleted and reported to the user. */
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
        waitUntil { store.state.systemFiles.any { it.name == AppFile.taskPreferences.path } }
        val file = store.state.systemFiles.first { it.name == AppFile.taskPreferences.path }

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
        assertTrue(actual = store.state.systemFiles.any { it.name == AppFile.taskPreferences.path })
    }

    /** Verifies that only the photos and videos of the camera count as files saved for the user, and that what libraries keep in the cache directory does not. */
    @Test
    fun onlyCameraFilesAreUserFiles() = runUnitTest {
        val userFiles = listOf("photo_1700000000000.jpg", "video_1700000000000.mp4", "video_1700000000000.mov")
        val libraryFiles = listOf("app.db.lck", "journal", "0a1b2c3d4e5f67890a1b2c3d4e5f6789.0", "my_photo_.jpg")

        userFiles.forEach { assertTrue(actual = DeviceFile(path = "/cache/$it", name = it, size = 1L, modifiedAt = null).isUserFile(), message = it) }
        libraryFiles.forEach { assertFalse(actual = DeviceFile(path = "/cache/$it", name = it, size = 1L, modifiedAt = null).isUserFile(), message = it) }
    }
}
