package com.app.builder.ui.navigation.file

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.platform.appDataPath
import com.app.builder.core.security.toUuid
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.FakePickedFile
import com.app.builder.data.storage.deleteFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.file.FileMetadata.Property
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.file.FileItem
import com.app.builder.ui.navigation.Screen

class FileListScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** A live file, modified in 2020. */
    private val alpha = FileMetadata(
        modifiedAt = Instant.parse(input = "2020-01-01T00:00:00Z"),
        name = "Alpha",
        userUuid = uuid(),
        contentType = "image/jpeg",
    )

    /** A live file, modified in 2021. */
    private val beta = FileMetadata(
        modifiedAt = Instant.parse(input = "2021-06-01T00:00:00Z"),
        name = "Beta",
        userUuid = uuid(),
        contentType = "video/mp4",
    )

    /** A deleted file, modified in 2019 and deleted in 2021, which the list never shows. */
    private val gamma = FileMetadata(
        modifiedAt = Instant.parse(input = "2019-01-01T00:00:00Z"),
        deletedAt = Instant.parse(input = "2021-01-01T00:00:00Z"),
        name = "Gamma",
        userUuid = uuid(),
        contentType = "audio/mp4",
    )

    /** Every [Property] name, so every property is searchable and visible unless a test narrows it. */
    private val allProperties = Property.entries.map { it.name }

    /**
     * Seeds [alpha], [beta] and [gamma], saves [preferences] as the file preferences, and waits for the store to list [count] files.
     *
     * @param preferences The action bar data the store filters and sorts with.
     * @param count The number of files the store is expected to list.
     * @return The state listing them.
     */
    private suspend fun listedState(preferences: ActionBarFile.Data, count: Int): FileListScreenState {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.fileUseCases.upsertFile(file = alpha)
        authenticatedUseCases.fileUseCases.upsertFile(file = beta)
        authenticatedUseCases.fileUseCases.upsertFile(file = gamma)
        AppFile.filePreferences.save { preferences }

        val store = store {
            FileListScreenStore(
                state = FileListScreenState(),
                router = router,
                fileUseCases = authenticatedUseCases.fileUseCases,
                userUseCases = authenticatedUseCases.userUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }
        return store.stateFlow.first { it.files.size == count }
    }

    /** Verifies that each listed file carries the name of its owner, or none when the owner is unknown, and that the user name is searchable. */
    @Test
    fun listsTheNameOfTheOwner() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val owned = alpha.copy(userUuid = FakeData.adminUser.uuid)
        authenticatedUseCases.fileUseCases.upsertFile(file = owned)
        authenticatedUseCases.fileUseCases.upsertFile(file = beta)
        AppFile.filePreferences.save { ActionBarFile.Data(sortProperty = Property.NAME.name, sortAscending = true, searchableProperties = allProperties, visibleProperties = allProperties) }

        val store = store {
            FileListScreenStore(
                state = FileListScreenState(),
                router = router,
                fileUseCases = authenticatedUseCases.fileUseCases,
                userUseCases = authenticatedUseCases.userUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }
        val listed = store.stateFlow.first { state -> state.files.size == 2 && state.files.any { it.userName != null } }.files
        assertEquals(expected = listOf(FileItem(file = owned, userName = FakeData.adminUser.name), FileItem(file = beta)), actual = listed)

        AppFile.filePreferences.save { ActionBarFile.Data(search = FakeData.adminUser.name, sortProperty = Property.NAME.name, searchableProperties = listOf(Property.USER_NAME.name), visibleProperties = allProperties) }
        assertEquals(expected = listOf(element = owned), actual = store.stateFlow.first { it.files.size == 1 }.files.map { it.file })
    }

    /**
     * Lists the files of [listedState].
     *
     * @param preferences The action bar data the store filters and sorts with.
     * @param count The number of files the store is expected to list.
     * @return The listed [FileItem]s, in display order.
     */
    private suspend fun listedFiles(preferences: ActionBarFile.Data, count: Int): List<FileItem> = listedState(preferences = preferences, count = count).files

    /**
     * Lists the files matching [search] within [searchableProperties].
     *
     * @param search The search text.
     * @param searchableProperties The property names to search within.
     * @return The names of the matching files.
     */
    private suspend fun search(search: String, vararg searchableProperties: Property): List<String?> = listedFiles(
        preferences = ActionBarFile.Data(
            search = search,
            searchableProperties = searchableProperties.map { it.name },
            visibleProperties = allProperties,
        ),
        count = 1
    ).map { it.file.name }

    /**
     * Lists every file sorted by [sortProperty].
     *
     * @param sortProperty The property name to sort by.
     * @param sortAscending Whether to sort in ascending order.
     * @return The names of the files, in display order.
     */
    private suspend fun sort(sortProperty: String, sortAscending: Boolean): List<String?> = listedFiles(
        preferences = ActionBarFile.Data(
            sortProperty = sortProperty,
            sortAscending = sortAscending,
            visibleProperties = allProperties,
        ),
        count = 2
    ).map { it.file.name }

    /** Verifies that a search matches the file's name, ignoring case. */
    @Test
    fun searchMatchesName() = runUnitTest {
        assertEquals(expected = listOf("Alpha"), actual = search(search = "ALP", Property.NAME))
    }

    /** Verifies that a search matches the file's content type. */
    @Test
    fun searchMatchesContentType() = runUnitTest {
        assertEquals(expected = listOf("Beta"), actual = search(search = "video", Property.CONTENT_TYPE))
    }

    /** Verifies that a search matches the file's modification time. */
    @Test
    fun searchMatchesModifiedAt() = runUnitTest {
        assertEquals(expected = listOf("Alpha"), actual = search(search = "2020", Property.MODIFIED_AT))
    }

    /** Verifies that a property the search does not support never matches, leaving the supported ones to decide. */
    @Test
    fun searchIgnoresUnsupportedProperties() = runUnitTest {
        assertEquals(expected = listOf("Beta"), actual = search(search = "Beta", Property.PUBLIC, Property.NAME))
    }

    /** Verifies that files are sorted by modification time in both directions. */
    @Test
    fun sortByModifiedAt() = runUnitTest {
        assertEquals(expected = listOf("Alpha", "Beta"), actual = sort(sortProperty = Property.MODIFIED_AT.name, sortAscending = true))
        assertEquals(expected = listOf("Beta", "Alpha"), actual = sort(sortProperty = Property.MODIFIED_AT.name, sortAscending = false))
    }

    /** Verifies that files are sorted by name. */
    @Test
    fun sortByName() = runUnitTest {
        assertEquals(expected = listOf("Beta", "Alpha"), actual = sort(sortProperty = Property.NAME.name, sortAscending = false))
    }

    /** Verifies that files are sorted by content type. */
    @Test
    fun sortByContentType() = runUnitTest {
        assertEquals(expected = listOf("Alpha", "Beta"), actual = sort(sortProperty = Property.CONTENT_TYPE.name, sortAscending = true))
    }

    /** Verifies that an unknown sort property lists every file without sorting them. */
    @Test
    fun sortIgnoresUnknownProperties() = runUnitTest {
        assertEquals(expected = setOf("Alpha", "Beta"), actual = sort(sortProperty = "UNKNOWN", sortAscending = true).toSet())
    }

    /** Verifies that only the visible properties are reported, ignoring unknown names, while the listed files stay whole. */
    @Test
    fun visiblePropertiesAreReported() = runUnitTest {
        val state = listedState(preferences = ActionBarFile.Data(visibleProperties = listOf("UNKNOWN", Property.NAME.name, Property.PUBLIC.name)), count = 2)

        assertEquals(expected = setOf(Property.NAME, Property.PUBLIC), actual = state.visibleProperties)
        assertEquals(expected = setOf(alpha.contentType, beta.contentType), actual = state.files.map { it.file.contentType }.toSet())
    }

    /** Verifies that deleted files are not listed. */
    @Test
    fun deletedFilesAreLeftOut() = runUnitTest {
        val items = listedFiles(preferences = ActionBarFile.Data(visibleProperties = allProperties), count = 2)

        assertEquals(expected = setOf("Alpha", "Beta"), actual = items.map { it.file.name }.toSet())
    }

    /** Verifies that the file of the detail screen in the back stack is reported as the selected file. */
    @Test
    fun selectedFileIsReported() = runUnitTest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        router.navigate(screen = Screen.FileList)
        router.navigate(screen = Screen.FileDetail(uuid = alpha.uuid.toString()))

        val store = store {
            FileListScreenStore(
                state = FileListScreenState(),
                router = router,
                fileUseCases = authenticatedUseCases.fileUseCases,
                userUseCases = authenticatedUseCases.userUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }
        val state = store.stateFlow.first { it.selectedFileUuid != null }

        assertEquals(expected = alpha.uuid.toString(), actual = state.selectedFileUuid)
    }

    /** Verifies that adding a picked file opens its detail screen, and that one over the size limit only shows a message. */
    @Test
    fun addsAPickedFile() = runUnitTest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val store = store { FileListScreenStore(state = FileListScreenState(), router = router, fileUseCases = useCases.fileUseCases, userUseCases = useCases.userUseCases, authenticationUseCases = useCases.authenticationUseCases) }

        ServerConfigs.set { it.copy(maxFileSize = 2) }
        store.send(action = FileListScreenAction.AddFile(file = FakePickedFile()))
        store.stateFlow.first { it.message == "file_too_large" && !it.adding }
        assertTrue(actual = router.backStack.isEmpty())

        ServerConfigs.reset()
        store.send(action = FileListScreenAction.AddFile(file = FakePickedFile()))
        store.stateFlow.first { it.message == null && !it.adding }
        val screen = assertIs<Screen.FileDetail>(value = router.backStack.single())
        val uuid = assertNotNull(actual = screen.uuid.toUuid())
        assertEquals(expected = "Plan.pdf", actual = useCases.fileUseCases.observeFile(uuid = uuid).first()?.name)
        deleteFile(path = "$appDataPath/uploads/$uuid")
    }
}
