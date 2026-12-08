package com.app.builder.ui.navigation.devicefiles

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.storage.AppFile
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.component.session.SessionStore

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
        AppFile.TaskPreferences.save { AppFile.ActionBarData(search = "query") }

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticationUseCases) }
        val store = store { DeviceFilesScreenStore(state = DeviceFilesScreenState()) }

        setUI { DeviceFilesScreen(sessionStore = sessionStore, store = store) }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()

        waitUntil { store.state.files.any { it.name == AppFile.TaskPreferences.path } }
        val file = store.state.files.first { it.name == AppFile.TaskPreferences.path }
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
        AppFile.TaskPreferences.save { AppFile.ActionBarData(search = "q".repeat(n = 2_048)) }

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticationUseCases) }
        val store = store { DeviceFilesScreenStore(state = DeviceFilesScreenState()) }

        setUI { DeviceFilesScreen(sessionStore = sessionStore, store = store) }

        waitUntil { store.state.files.any { it.name == AppFile.TaskPreferences.path } }
        val size = assertNotNull(actual = store.state.files.first { it.name == AppFile.TaskPreferences.path }.size)
        assertTrue(actual = Regex(pattern = """^\d+\.\d KB$""").matches(input = size), message = size)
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
}
