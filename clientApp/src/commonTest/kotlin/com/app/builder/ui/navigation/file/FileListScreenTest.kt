package com.app.builder.ui.navigation.file

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.collections.immutable.toPersistentList
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.file.FileMetadata
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.count
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class FileListScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, files = true) }
    }

    /** Verifies that the file list displays a seeded file and an add action, and that tapping its card navigates to its detail screen. */
    @Test
    fun fileScreen() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.fileUseCases.upsertFile(file = FakeData.file)

        // The list store only emits once FilePreferences holds data, and it is the filters store that seeds that file, so it has to be wired up as the provider does.
        val properties = FileMetadata.Property.entries.map { it.name }.toPersistentList()
        val defaults = ActionBarFile.Data(
            search = "",
            sortProperty = FileMetadata.Property.MODIFIED_AT.name,
            sortAscending = false,
            visibleProperties = properties,
            searchableProperties = properties,
        )
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }
        val filtersStore = store {
            FiltersStore(
                state = FiltersState(visibleProperties = properties, searchableProperties = properties),
                actionBarFile = AppFile.filePreferences,
                defaults = defaults
            )
        }
        val fileListScreenStore = store {
            FileListScreenStore(
                state = FileListScreenState(),
                router = router,
                fileUseCases = authenticatedUseCases.fileUseCases,
                userUseCases = authenticatedUseCases.userUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }

        setUI {
            FileListScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = fileListScreenStore
            )
        }

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { fileListScreenStore.state.files.size == 1 }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "action_add").assertIsDisplayed()
        onNodeWithText(text = "navigation_file").assertIsSelected()

        onNodeWithTag(testTag = "file_list").assertIsDisplayed()
        onNodeWithTag(testTag = "file_list").count(count = 1)

        waitUntil { filtersStore.state.count == 1 }
        if (!filtersStore.state.filtersExpanded) onNodeWithTag(testTag = "action_expand").performClick()
        onNodeWithTag(testTag = "action_count").assertTextEquals("1")

        onNodeWithTag(testTag = "file_row_0").assertIsDisplayed().performClick()
        val fileDetailScreen = Screen.FileDetail(uuid = fileListScreenStore.state.files.first().file.uuid.toString())
        assertEquals(expected = listOf(fileDetailScreen), actual = router.backStack.toList())
        waitUntil { fileListScreenStore.state.openFileUuid == fileListScreenStore.state.files.first().file.uuid.toString() }
    }

    /** Verifies that the selected file follows the file detail screen in the backstack, however it got there. */
    @Test
    fun selectionFollowsDetailScreen() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val otherFile = FakeData.file.copy(uuid = uuid(), name = "Other")
        authenticatedUseCases.fileUseCases.upsertFile(file = FakeData.file)
        authenticatedUseCases.fileUseCases.upsertFile(file = otherFile)

        // The list store only emits once FilePreferences holds data, and it is the filters store that seeds that file, so it has to be wired up as the provider does.
        val properties = FileMetadata.Property.entries.map { it.name }.toPersistentList()
        val defaults = ActionBarFile.Data(
            search = "",
            sortProperty = FileMetadata.Property.MODIFIED_AT.name,
            sortAscending = false,
            visibleProperties = properties,
            searchableProperties = properties,
        )
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }
        val filtersStore = store {
            FiltersStore(
                state = FiltersState(visibleProperties = properties, searchableProperties = properties),
                actionBarFile = AppFile.filePreferences,
                defaults = defaults
            )
        }
        val fileListScreenStore = store {
            FileListScreenStore(
                state = FileListScreenState(),
                router = router,
                fileUseCases = authenticatedUseCases.fileUseCases,
                userUseCases = authenticatedUseCases.userUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }

        setUI {
            FileListScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = fileListScreenStore
            )
        }
        waitUntil { fileListScreenStore.state.files.size == 2 }
        fun selectedUuids() = fileListScreenStore.state.let { state -> state.files.map { it.file.uuid.toString() }.filter { it == state.openFileUuid } }

        router.navigate(screen = Screen.FileList)
        router.navigate(screen = Screen.FileDetail(uuid = otherFile.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(otherFile.uuid.toString()) }

        router.navigate(screen = Screen.FileDetail(uuid = FakeData.file.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(FakeData.file.uuid.toString()) }

        router.navigate(screen = Screen.FileDetail(uuid = uuid().toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids().isEmpty() }

        router.navigate(screen = Screen.FileDetail(uuid = otherFile.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        waitForIdle()
        waitUntil { selectedUuids() == listOf(otherFile.uuid.toString()) }
        router.back()
        waitForIdle()
        waitUntil { selectedUuids().isEmpty() }
    }
}
