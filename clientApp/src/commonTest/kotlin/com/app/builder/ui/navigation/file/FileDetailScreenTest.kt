package com.app.builder.ui.navigation.file

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class FileDetailScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, files = true) }
    }

    /**
     * Stores [file] as the admin, then logs in with [credentials].
     *
     * @param credentials The credentials to log in with once the file is stored.
     * @param file The file to store.
     * @return The admin's [UseCases].
     */
    private suspend fun storedFileUseCases(credentials: UserCredentials = FakeData.adminCredentials, file: FileMetadata = FakeData.file): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.fileUseCases.upsertFile(file = file)
        if (credentials != FakeData.adminCredentials) useCases.authenticationUseCases.login(credentials = credentials)
        return useCases
    }

    /**
     * Renders the file detail screen of the file with [fileUuid] with an action bar offering every file detail action, as the file entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @param fileUuid The UUID of the file to display.
     * @return The [FileDetailScreenStore] and the [SessionStore] rendered.
     */
    private fun ComposeUiTest.setFileDetailScreen(useCases: UseCases, fileUuid: Uuid = FakeData.file.uuid): Pair<FileDetailScreenStore, SessionStore> {
        val store = store {
            FileDetailScreenStore(
                state = FileDetailScreenState(),
                router = router,
                fileUseCases = useCases.fileUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                fileUuid = fileUuid.toString()
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store { FiltersStore(state = FiltersState()) }

        setUI {
            FileDetailScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = store,
            )
        }

        return store to sessionStore
    }

    /** Verifies that the file detail screen displays the name, the content type and the missing size of the loaded file. */
    @Test
    fun fileDetailScreen() = runUITest {
        val useCases = storedFileUseCases()

        val store = store {
            FileDetailScreenStore(
                state = FileDetailScreenState(),
                router = router,
                fileUseCases = useCases.fileUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                fileUuid = FakeData.file.uuid.toString()
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store { FiltersStore(state = FiltersState()) }

        setUI {
            FileDetailScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                store = store,
            )
        }

        assertTrue(actual = router.backStack.isEmpty())
        waitUntil { store.state.item != null }

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNode(matcher = isSelected() and hasText(text = "navigation_file")).assertIsDisplayed()

        onNodeWithText(text = "file_name").assertIsDisplayed()
        onNodeWithText(text = FakeData.file.name).assertIsDisplayed()
        onNodeWithText(text = FakeData.file.contentType).assertExists()
        onNodeWithText(text = "file_not_uploaded").assertExists()
    }

    /** Verifies that a user with write permission views the file read only, with the edit and delete buttons available. */
    @Test
    fun viewFile() = runUITest {
        val [store, sessionStore] = setFileDetailScreen(useCases = storedFileUseCases())

        waitUntil { store.state.item != null && sessionStore.state.account != null }
        assertFalse(actual = store.state.editing)
        onNodeWithText(text = FakeData.file.name).assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
        onNodeWithTag(testTag = "action_cancel").assertDoesNotExist()
    }

    /** Verifies that a user with only read permission views the file read only, without any of the edit buttons. */
    @Test
    fun readOnlyFile() = runUITest {
        grantFiles(PermissionAction.READ, scope = PermissionScope.ALL)
        val [store, sessionStore] = setFileDetailScreen(useCases = storedFileUseCases(credentials = FakeData.credentials))

        waitUntil { store.state.item != null && sessionStore.state.user?.name == FakeData.user.name }
        onNodeWithText(text = FakeData.file.name).assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
        onNodeWithTag(testTag = "action_cancel").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that the viewed file follows the changes to the stored file. */
    @Test
    fun viewFollowsFile() = runUITest {
        val useCases = storedFileUseCases()
        val [store, _] = setFileDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        useCases.fileUseCases.upsertFile(file = FakeData.file.copy(name = "Remote name"))

        waitUntil { store.state.item?.file?.name == "Remote name" }
        onNodeWithText(text = "Remote name").assertIsDisplayed()
    }

    /** Verifies that the edit button makes the file editable, swaps the buttons and stops following the stored file. */
    @Test
    fun editFile() = runUITest {
        val useCases = storedFileUseCases()
        val [store, _] = setFileDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }

        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()

        onNodeWithText(text = FakeData.file.name).assertIsEnabled().performTextReplacement(text = "New name")
        onNodeWithTag(testTag = "file_public").performScrollTo().performClick()
        waitForIdle()

        useCases.fileUseCases.upsertFile(file = FakeData.file.copy(name = "Remote name"))
        useCases.fileUseCases.observeFile(uuid = FakeData.file.uuid).first { it?.name == "Remote name" }
        waitForIdle()

        assertEquals(expected = "New name", actual = store.state.item?.file?.name)
        assertEquals(expected = true, actual = store.state.item?.file?.public)
    }

    /** Verifies that the save button persists the edits and goes back to viewing the file. */
    @Test
    fun saveFile() = runUITest {
        val useCases = storedFileUseCases()
        val [store, _] = setFileDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithText(text = FakeData.file.name).performTextReplacement(text = "New name")
        onNodeWithTag(testTag = "file_public").performScrollTo().performClick()
        onNodeWithTag(testTag = "action_save").performClick()
        waitUntil { !store.state.editing }

        val saved = useCases.fileUseCases.observeFile(uuid = FakeData.file.uuid).first { it?.name == "New name" }
        assertEquals(expected = true, actual = saved?.public)
        onNodeWithText(text = "New name").assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_save").assertDoesNotExist()
    }

    /** Verifies that the cancel button discards the edits, reloads the stored file and goes back to viewing it. */
    @Test
    fun cancelEdit() = runUITest {
        val useCases = storedFileUseCases()
        val [store, _] = setFileDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithText(text = FakeData.file.name).performTextReplacement(text = "New name")
        onNodeWithTag(testTag = "action_cancel").performClick()
        waitUntil { !store.state.editing }

        waitUntil { store.state.item?.file?.name == FakeData.file.name }
        onNodeWithText(text = FakeData.file.name).assert(matcher = !hasSetTextAction())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_cancel").assertDoesNotExist()
        val stored = useCases.fileUseCases.observeFile(uuid = FakeData.file.uuid).first()
        assertEquals(expected = FakeData.file.name, actual = stored?.name)
    }

    /** Verifies that the delete action soft deletes the file, bumping its modification time, and navigates back. */
    @Test
    fun deleteFile() = runUITest {
        val useCases = storedFileUseCases()

        router.navigate(screen = Screen.FileList, option = Router.NavOption.ADD)
        router.navigate(screen = Screen.FileDetail(uuid = FakeData.file.uuid.toString()), option = Router.NavOption.ADD)

        val [store, _] = setFileDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed().performClick()
        waitForIdle()

        assertEquals(expected = listOf<Any>(Screen.FileList), actual = router.backStack.toList())
        val deleted = useCases.fileUseCases.observeFile(uuid = FakeData.file.uuid).first()
        assertNotNull(actual = deleted?.deletedAt)
        assertEquals(expected = deleted.deletedAt, actual = deleted.modifiedAt)
    }

    /** Verifies that a deleted file hides edit, and that its delete toggle restores it, clearing its deletion, bumping its modification time, keeping viewing it and showing edit again. */
    @Test
    fun restoreFile() = runUITest {
        val useCases = storedFileUseCases()
        val deletedFile = FakeData.file.copy(deletedAt = now())
        useCases.fileUseCases.upsertFile(file = deletedFile)
        val [store, _] = setFileDetailScreen(useCases = useCases)

        waitUntil { store.state.item?.file?.deletedAt != null }
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed().performClick()
        waitUntil { store.state.item?.file?.deletedAt == null }

        val restored = useCases.fileUseCases.observeFile(uuid = FakeData.file.uuid).first { it?.deletedAt == null }
        assertTrue(actual = restored!!.modifiedAt > deletedFile.modifiedAt)
        assertTrue(actual = router.backStack.isEmpty())
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed()
    }

    /** Verifies that the edit and delete buttons stay hidden while the file is not loaded, here because it does not exist. */
    @Test
    fun missingFile() = runUITest {
        val useCases = storedFileUseCases()
        val [store, sessionStore] = setFileDetailScreen(useCases = useCases, fileUuid = uuid())

        waitUntil { sessionStore.state.account != null }
        waitForIdle()
        assertNull(actual = store.state.item)
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that the metadata section starts collapsed, and that its expand button and its header row each expand and collapse its entries. */
    @Test
    fun metadataSectionExpandsAndCollapses() = runUITest {
        val [store] = setFileDetailScreen(useCases = storedFileUseCases())

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "section_metadata").assertExists()
        onNodeWithText(text = FakeData.file.uuid.toString()).assertDoesNotExist()

        onNodeWithTag(testTag = "section_metadata_expand").performScrollTo().performClick()
        onNodeWithText(text = FakeData.file.uuid.toString()).assertExists()
        onNodeWithTag(testTag = "section_metadata_expand").performScrollTo().performClick()
        onNodeWithText(text = FakeData.file.uuid.toString()).assertDoesNotExist()

        onNodeWithTag(testTag = "section_metadata_header").performScrollTo().performClick()
        onNodeWithText(text = FakeData.file.uuid.toString()).assertExists()
        onNodeWithTag(testTag = "section_metadata_header").performScrollTo().performClick()
        onNodeWithText(text = FakeData.file.uuid.toString()).assertDoesNotExist()
    }

    /**
     * Makes [FakeData.credentials] log in to an account granted [actions] on files.
     *
     * @param actions The file actions granted.
     * @param scope The files the actions are granted on.
     */
    private fun grantFiles(vararg actions: PermissionAction, scope: PermissionScope = PermissionScope.MINE) {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.FILE to actions.associateWith { scope }))
        mockServer.logins = mockServer.logins + (FakeData.credentials to FakeData.authentication.copy(account = account))
    }

    /** Verifies that a user that reads and edits only its own files edits a file it owns, without the delete button. */
    @Test
    fun ownFileIsEditable() = runUITest {
        grantFiles(PermissionAction.READ, PermissionAction.EDIT)
        val useCases = storedFileUseCases(credentials = FakeData.credentials, file = FakeData.file.copy(userUuid = FakeData.user.uuid))
        val [store, sessionStore] = setFileDetailScreen(useCases = useCases)

        waitUntil { store.state.item?.userName == FakeData.user.name && sessionStore.state.user?.name == FakeData.user.name }
        onNodeWithTag(testTag = "file_user_name").assertExists()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed().performClick()

        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "file_user_name").assertExists()
    }

    /** Verifies that a user that only reads files views a file owned by another user read only. */
    @Test
    fun fileOfAnotherUserIsReadOnly() = runUITest {
        grantFiles(PermissionAction.READ, scope = PermissionScope.ALL)
        val useCases = storedFileUseCases(credentials = FakeData.credentials, file = FakeData.file.copy(userUuid = FakeData.adminUser.uuid))
        val [store, sessionStore] = setFileDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null && sessionStore.state.user?.name == FakeData.user.name }
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that a blank name is not saved and keeps the file in edit mode. */
    @Test
    fun blankNameIsNotSaved() = runUITest {
        val useCases = storedFileUseCases()
        val [store, _] = setFileDetailScreen(useCases = useCases)

        waitUntil { store.state.item != null }
        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithText(text = FakeData.file.name).performTextReplacement(text = " ")
        waitUntil { store.state.item?.file?.name == " " }
        onNodeWithTag(testTag = "action_save").performClick()
        waitForIdle()

        assertTrue(actual = store.state.editing)
        assertEquals(expected = FakeData.file.name, actual = useCases.fileUseCases.observeFile(uuid = FakeData.file.uuid).first()?.name)
    }

    /** Verifies that a file without a content shows neither content button. */
    @Test
    fun contentButtonsHiddenWithoutContent() = runUITest {
        val [store, _] = setFileDetailScreen(useCases = storedFileUseCases())

        waitUntil { store.state.item != null }
        waitForIdle()
        onNodeWithTag(testTag = "file_open").assertDoesNotExist()
        onNodeWithTag(testTag = "file_download").assertDoesNotExist()
    }

    /** Verifies that an uploaded file shows both content buttons, hides them while it is edited, and that each tells when the content cannot be downloaded. */
    @Test
    fun contentButtonsOfAnUploadedFile() = runUITest {
        val [store, _] = setFileDetailScreen(useCases = storedFileUseCases(file = FakeData.file.copy(size = 3)))

        waitUntil { store.state.available }
        listOf("file_open", "file_download").forEach { tag ->
            onNodeWithTag(testTag = tag).performScrollTo().performClick()
            waitUntil { store.state.message == "file_unable_to_download" }
            store.send(action = FileDetailScreenAction.DismissMessage)
            waitUntil { store.state.message == null && !store.state.opening && !store.state.downloading }
        }

        onNodeWithTag(testTag = "action_edit").performClick()
        waitUntil { store.state.editing }
        onNodeWithTag(testTag = "file_open").assertDoesNotExist()
        onNodeWithTag(testTag = "file_download").assertDoesNotExist()
    }

    /** Verifies that an uploaded file of a type that is not openable can only be downloaded. */
    @Test
    fun openButtonHiddenForOtherTypes() = runUITest {
        val [store, _] = setFileDetailScreen(useCases = storedFileUseCases(file = FakeData.file.copy(name = "Setup.exe", size = 3)))

        waitUntil { store.state.available }
        onNodeWithTag(testTag = "file_download").assertExists()
        onNodeWithTag(testTag = "file_open").assertDoesNotExist()
    }
}
