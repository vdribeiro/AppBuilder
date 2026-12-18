package com.app.builder.ui.navigation.nfc

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.devicelocation.DeviceLocationProvider
import com.app.builder.core.nfc.NfcContent
import com.app.builder.core.nfc.NfcController
import com.app.builder.core.nfc.NfcRecord
import com.app.builder.core.nfc.NfcTag
import com.app.builder.core.security.uuid
import com.app.builder.data.http.TAG_SECRET
import com.app.builder.domain.EntityType
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.building.Building
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.user.User
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.LocalNfcController
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.devicelocation.LocalDeviceLocationProvider
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.building.BuildingItem
import com.app.builder.ui.feature.building.buildingLinkPickerStore
import com.app.builder.ui.feature.devicelocation.deviceLocationLinkPickerStore
import com.app.builder.ui.feature.equipment.equipmentLinkPickerStore
import com.app.builder.ui.feature.material.materialLinkPickerStore
import com.app.builder.ui.feature.task.taskLinkPickerStore
import com.app.builder.ui.feature.timepunch.timePunchLinkPickerStore
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.feature.user.accountLinkPickerStore
import com.app.builder.ui.feature.user.userLinkPickerStore
import com.app.builder.ui.permission.LocalPermissionManager
import com.app.builder.ui.permission.Permission
import com.app.builder.ui.permission.PermissionManager
import com.app.builder.core.devicelocation.DeviceLocation as DeviceLocationFix

/** A location provider that reports itself available, without reaching any platform location API. */
private class AvailableDeviceLocationProvider: DeviceLocationProvider() {
    override val available: Boolean = true
}

/** Grants every permission without reaching any platform permission API. */
private class GrantingPermissionManager: PermissionManager() {
    override suspend fun hasPermission(permission: Permission): Boolean = true
}

/**
 * Reports the given availability and records what it is asked to write, without reaching any platform NFC API.
 *
 * @property available Whether the controller reports an NFC adapter.
 */
private class FakeNfcController(override val available: Boolean): NfcController() {
    /** Records handed to every write session, in order. */
    val written = mutableListOf<List<NfcRecord>>()
    /** Whether each read session sends its tag to the tag provider, in order. */
    val dispatched = mutableListOf<Boolean>()
    /** The callback handed to the active session. */
    private var onResult: ((Result) -> Unit)? = null

    override fun platformRead(dispatch: Boolean, onResult: (Result) -> Unit) {
        dispatched += dispatch
        this.onResult = onResult
    }

    override fun platformWrite(records: List<NfcRecord>, onResult: (Result) -> Unit) {
        written += records
        this.onResult = onResult
    }

    override fun platformStop() {
        onResult = null
    }

    /**
     * Ends the session with [result], as a platform session that reached a tag does.
     *
     * @param result The outcome of the session.
     */
    fun finish(result: Result) {
        onResult?.invoke(result)
        stop()
    }
}

class NfcScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, nfc = true, tasks = true, buildings = true, equipments = true, materials = true) }
    }

    /**
     * The stores a test drives and inspects.
     *
     * @property store The NFC screen store.
     * @property buildingPickerStore The building picker store.
     * @property accountPickerStore The account picker store.
     */
    private data class NfcStores(
        val store: NfcScreenStore,
        val buildingPickerStore: LinkPickerStore<Building, BuildingItem>,
        val accountPickerStore: LinkPickerStore<User, UserItem>,
    )

    /**
     * Logs in with [credentials], stores [FakeData.building] and renders the NFC screen backed by the given controller, with single pickers, as the NFC entry provider does.
     *
     * @param nfcController The controller the screen drives.
     * @param credentials The credentials to log in with.
     * @param visible If the screen is in the composition.
     * @param deviceLocationProvider The location provider the screen reads.
     * @param permissionManager The permission manager the screen asks for the location permission.
     * @param lastKnownLocation The last known location the store fills the coordinates with.
     * @return The stores backing the screen.
     */
    private suspend fun ComposeUiTest.setUpScreen(
        nfcController: NfcController,
        credentials: UserCredentials = FakeData.adminCredentials,
        visible: () -> Boolean = { true },
        deviceLocationProvider: DeviceLocationProvider = DeviceLocationProvider(),
        permissionManager: PermissionManager = PermissionManager(),
        lastKnownLocation: DeviceLocationFix? = null,
    ): NfcStores {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = credentials)
        useCases.buildingUseCases.upsertBuilding(building = FakeData.building)

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val store = store {
            NfcScreenStore(
                state = NfcScreenState(),
                authenticationUseCases = useCases.authenticationUseCases,
                accountUseCases = useCases.accountUseCases,
                registeredCodeUseCases = useCases.registeredCodeUseCases,
                lastKnownLocation = { lastKnownLocation }
            )
        }
        val buildingPickerStore = store { buildingLinkPickerStore(buildingUseCases = useCases.buildingUseCases, single = true) }
        val equipmentPickerStore = store { equipmentLinkPickerStore(equipmentUseCases = useCases.equipmentUseCases, single = true) }
        val materialPickerStore = store { materialLinkPickerStore(materialUseCases = useCases.materialUseCases, single = true) }
        val taskPickerStore = store { taskLinkPickerStore(taskUseCases = useCases.taskUseCases, userUseCases = useCases.userUseCases, authenticationUseCases = useCases.authenticationUseCases, single = true) }
        val timePunchPickerStore = store {
            timePunchLinkPickerStore(
                timePunchUseCases = useCases.timePunchUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                single = true
            )
        }
        val deviceLocationPickerStore = store {
            deviceLocationLinkPickerStore(
                deviceLocationUseCases = useCases.deviceLocationUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases,
                single = true
            )
        }
        val userPickerStore = store { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) }
        val accountPickerStore = store { accountLinkPickerStore(userUseCases = useCases.userUseCases, accountUseCases = useCases.accountUseCases, single = true) }
        val buildingFiltersStore = store { FiltersStore(state = FiltersState()) }
        val equipmentFiltersStore = store { FiltersStore(state = FiltersState()) }
        val materialFiltersStore = store { FiltersStore(state = FiltersState()) }
        val taskFiltersStore = store { FiltersStore(state = FiltersState()) }
        val timePunchFiltersStore = store { FiltersStore(state = FiltersState()) }
        val deviceLocationFiltersStore = store { FiltersStore(state = FiltersState()) }
        val userFiltersStore = store { FiltersStore(state = FiltersState()) }

        setUI {
            CompositionLocalProvider(
                LocalNfcController provides nfcController,
                LocalDeviceLocationProvider provides deviceLocationProvider,
                LocalPermissionManager provides permissionManager,
            ) {
                if (visible()) NfcScreen(
                    sessionStore = sessionStore,
                    buildingFiltersStore = buildingFiltersStore,
                    buildingPickerStore = buildingPickerStore,
                    equipmentFiltersStore = equipmentFiltersStore,
                    equipmentPickerStore = equipmentPickerStore,
                    materialFiltersStore = materialFiltersStore,
                    materialPickerStore = materialPickerStore,
                    taskFiltersStore = taskFiltersStore,
                    taskPickerStore = taskPickerStore,
                    timePunchFiltersStore = timePunchFiltersStore,
                    timePunchPickerStore = timePunchPickerStore,
                    deviceLocationFiltersStore = deviceLocationFiltersStore,
                    deviceLocationPickerStore = deviceLocationPickerStore,
                    userFiltersStore = userFiltersStore,
                    userPickerStore = userPickerStore,
                    accountPickerStore = accountPickerStore,
                    store = store
                )
            }
        }
        return NfcStores(store = store, buildingPickerStore = buildingPickerStore, accountPickerStore = accountPickerStore)
    }

    /**
     * Waits for the write permission and opens the write tab.
     *
     * @param store The NFC screen store.
     */
    private fun ComposeUiTest.openWriteTab(store: NfcScreenStore) {
        waitUntil { store.state.writable }
        onNodeWithText(text = "nfc_write").performClick()
        waitUntil { store.state.tab == NfcTab.WRITE }
    }

    /** Verifies that without an NFC adapter the screen only shows the not supported label. */
    @Test
    fun unavailable() = runUITest {
        setUpScreen(nfcController = FakeNfcController(available = false))

        onNodeWithText(text = "nfc_not_supported").assertIsDisplayed()
        onNodeWithTag(testTag = "nfc_tabs").assertDoesNotExist()
        onNodeWithText(text = "nfc_scan_start").assertDoesNotExist()
    }

    /** Verifies that changing tab stops the active session and shows the content of the selected tab. */
    @Test
    fun changeTabStopsTheSession() = runUITest {
        val nfcController = FakeNfcController(available = true)
        val [store, _] = setUpScreen(nfcController = nfcController)

        waitUntil { store.state.writable }
        onNodeWithText(text = "nfc_scan_start").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Scanning }

        onNodeWithText(text = "nfc_write").performClick()
        waitUntil { store.state.tab == NfcTab.WRITE && nfcController.state.value == NfcController.State.Idle }
        onNodeWithText(text = "nfc_scan_start").assertDoesNotExist()
        onNodeWithTag(testTag = "nfc_write_tag").assertIsEnabled().performClick()
        waitUntil { nfcController.state.value == NfcController.State.Writing }

        onNodeWithText(text = "nfc_scan").performClick()
        waitUntil { store.state.tab == NfcTab.READ && nfcController.state.value == NfcController.State.Idle }
        onNodeWithTag(testTag = "nfc_write_tag").assertDoesNotExist()
        onNodeWithText(text = "nfc_scan_start").assertIsEnabled()
    }

    /** Verifies that leaving the screen stops the session it started. */
    @Test
    fun stopOnLeave() = runUITest {
        val nfcController = FakeNfcController(available = true)
        var visible by mutableStateOf(value = true)
        setUpScreen(nfcController = nfcController, visible = { visible })

        onNodeWithText(text = "nfc_scan_start").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Scanning }

        visible = false
        waitUntil { nfcController.state.value == NfcController.State.Idle }
    }

    /** Verifies that the scan button follows the controller from idle to scanning and back, and that a scan only reads the tag. */
    @Test
    fun scan() = runUITest {
        val nfcController = FakeNfcController(available = true)
        setUpScreen(nfcController = nfcController)

        onNodeWithText(text = "nfc_scan_start").assertIsEnabled()
        onNodeWithText(text = "nfc_stop").assertDoesNotExist()

        onNodeWithText(text = "nfc_scan_start").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Scanning }

        assertEquals(expected = listOf(false), actual = nfcController.dispatched)
        onNodeWithText(text = "nfc_scan_start").assertDoesNotExist()
        onNodeWithText(text = "nfc_stop").assertIsEnabled().performClick()
        waitUntil { nfcController.state.value == NfcController.State.Idle }

        onNodeWithText(text = "nfc_scan_start").assertIsEnabled()
    }

    /** Verifies that the last tag read is described by what each of its instructions does. */
    @Test
    fun scanDescribesTheInstructions() = runUITest {
        val nfcController = FakeNfcController(available = true)
        setUpScreen(nfcController = nfcController)
        val records = listOf(
            NfcRecord.Open(entityType = EntityType.TASK),
            NfcRecord.Open(entityType = EntityType.BUILDING, entityUuid = FakeData.building.uuid),
            NfcRecord.Upsert(entityType = EntityType.MATERIAL),
            NfcRecord.Upsert(entityType = EntityType.TIME_PUNCH),
            NfcRecord.Raw(format = NfcRecord.Raw.Format.URI, content = "https://example.com"),
            NfcRecord.Raw(format = NfcRecord.Raw.Format.MIME, mimeType = "application/example", content = "Hello"),
            NfcRecord.Login(userUuid = FakeData.adminUser.uuid, secret = "secret"),
        )

        onNodeWithText(text = "nfc_scan_start").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Scanning }
        nfcController.finish(result = NfcController.Result.Read(tag = NfcTag(id = "tag", records = records, contents = records.map { NfcContent(type = "mime", value = "") })))

        val description = "nfc_tag_action_open_list\nnfc_tag_action_open\nnfc_tag_action_upsert\nnfc_tag_action_upsert\nnfc_tag_action_uri\nnfc_tag_action_mime\nnfc_tag_action_login"
        waitUntil { onAllNodes(matcher = hasText(text = description)).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Verifies that the outcome of a scan shows in a snackbar: a read tag, also one without instructions for this app, and a failed read. */
    @Test
    fun scanResult() = runUITest {
        val nfcController = FakeNfcController(available = true)
        setUpScreen(nfcController = nfcController)

        onNodeWithText(text = "nfc_scan_start").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Scanning }
        nfcController.finish(result = NfcController.Result.Read(tag = NfcTag(id = "tag", records = listOf(NfcRecord.Raw(format = NfcRecord.Raw.Format.TEXT, content = "Hello")))))
        waitUntil { onAllNodes(matcher = hasText(text = "nfc_tag_read")).fetchSemanticsNodes().isNotEmpty() }

        onNodeWithText(text = "nfc_scan_start").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Scanning }
        nfcController.finish(result = NfcController.Result.ReadFailed)
        waitUntil { onAllNodes(matcher = hasText(text = "nfc_tag_read_failed")).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Verifies that the values of the last tag read are always shown: empty before a scan, then the identifier, technology, capacity, writable and password protection flags, every record of the read tag, including the ones of other apps, and what they do. */
    @Test
    fun scanShowsTheTag() = runUITest {
        val nfcController = FakeNfcController(available = true)
        setUpScreen(nfcController = nfcController)
        listOf("nfc_tag_id", "nfc_tag_technologies", "nfc_tag_size", "nfc_tag_writable", "nfc_tag_protected", "nfc_tag_contents", "nfc_tag_description").forEach {
            onNode(matcher = hasText(text = it) and hasAnyAncestor(matcher = hasTestTag(testTag = "nfc_tag"))).assertExists()
        }

        onNodeWithText(text = "nfc_scan_start").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Scanning }
        nfcController.finish(
            result = NfcController.Result.Read(
                tag = NfcTag(
                    id = "04A1B2",
                    records = listOf(NfcRecord.Raw(format = NfcRecord.Raw.Format.TEXT, content = "Hello")),
                    contents = listOf(NfcContent(type = "text", value = "Hello"), NfcContent(type = "uri", value = "https://example.com")),
                    technologies = listOf("NfcA", "Ndef"),
                    size = 137,
                    writable = true,
                    passwordProtected = false
                )
            )
        )
        waitUntil { onAllNodes(matcher = hasText(text = "04A1B2")).fetchSemanticsNodes().isNotEmpty() }

        listOf("04A1B2", "NfcA, Ndef", "137", "nfc_tag_yes", "nfc_tag_no", "nfc_tag_contents", "nfc_tag_content_text: Hello\nnfc_tag_content_uri: https://example.com", "nfc_tag_action_text\nnfc_tag_action_unknown").forEach {
            onNode(matcher = hasText(text = it) and hasAnyAncestor(matcher = hasTestTag(testTag = "nfc_tag"))).assertExists()
        }
    }

    /** Verifies that the write button writes the open instruction of the default entity type, which opens the user list, and turns into the cancel button until the write is canceled, with the write form disabled while writing. */
    @Test
    fun write() = runUITest {
        val nfcController = FakeNfcController(available = true)
        val [store, _] = setUpScreen(nfcController = nfcController)

        openWriteTab(store = store)
        waitUntil { store.state.loginWritable }
        onNodeWithTag(testTag = "nfc_entity_pick").assertTextEquals("nfc_entity_any")
        onNodeWithTag(testTag = "nfc_write_tag").assertIsEnabled().performClick()
        waitUntil { nfcController.state.value == NfcController.State.Writing }

        assertEquals(expected = listOf(listOf<NfcRecord>(NfcRecord.Open(entityType = EntityType.ACCOUNT))), actual = nfcController.written)
        onNodeWithText(text = "nfc_write_tag").assertDoesNotExist()
        onNodeWithTag(testTag = "nfc_entity_pick").assertIsNotEnabled()

        onNodeWithText(text = "nfc_write_cancel").assertIsDisplayed().performClick()
        waitUntil { nfcController.state.value == NfcController.State.Idle }

        onNodeWithText(text = "nfc_write_cancel").assertDoesNotExist()
        onNodeWithText(text = "nfc_write_tag").assertIsEnabled()
        assertTrue(actual = nfcController.written.size == 1)
    }

    /** Verifies that the outcome of a write shows in a snackbar: a written tag and a failed write. */
    @Test
    fun writeResult() = runUITest {
        val nfcController = FakeNfcController(available = true)
        val [store, _] = setUpScreen(nfcController = nfcController)

        openWriteTab(store = store)
        onNodeWithTag(testTag = "nfc_write_tag").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Writing }
        nfcController.finish(result = NfcController.Result.Written(id = "tag", records = nfcController.written.last()))
        waitUntil { onAllNodes(matcher = hasText(text = "nfc_tag_written")).fetchSemanticsNodes().isNotEmpty() }
        onNodeWithText(text = "nfc_write_cancel").assertDoesNotExist()

        onNodeWithTag(testTag = "nfc_write_tag").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Writing }
        nfcController.finish(result = NfcController.Result.WriteFailed)
        waitUntil { onAllNodes(matcher = hasText(text = "nfc_tag_write_failed")).fetchSemanticsNodes().isNotEmpty() }
    }

    /** Verifies that the create instruction is written for the entity type alone, without an entity to pick. */
    @Test
    fun writeUpsert() = runUITest {
        val nfcController = FakeNfcController(available = true)
        val [store, _] = setUpScreen(nfcController = nfcController)

        openWriteTab(store = store)
        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.TIME_PUNCH))
        onNodeWithText(text = "nfc_record_upsert").performClick()
        waitUntil { store.state.kind == NfcRecordKind.UPSERT }
        onNodeWithTag(testTag = "nfc_entity_pick").assertDoesNotExist()
        onNodeWithTag(testTag = "nfc_write_tag").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Writing }

        assertEquals(expected = listOf(listOf<NfcRecord>(NfcRecord.Upsert(entityType = EntityType.TIME_PUNCH))), actual = nfcController.written)
    }

    /** Verifies that a building picked in the picker and confirmed is the entity the open instruction is written for, until it is cleared. */
    @Test
    fun writeOpenForPickedEntity() = runUITest {
        val nfcController = FakeNfcController(available = true)
        val [store, buildingPickerStore] = setUpScreen(nfcController = nfcController)
        val building = FakeData.building

        openWriteTab(store = store)
        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.BUILDING))
        waitUntil { buildingPickerStore.state.items.any { it.building.uuid == building.uuid } }
        onNodeWithTag(testTag = "nfc_entity_pick").assertTextEquals("nfc_entity_any").performClick()
        waitUntil { buildingPickerStore.state.open }
        onNodeWithTag(testTag = "building_row_${buildingPickerStore.state.items.indexOfFirst { it.building.uuid == building.uuid }}").performClick()
        waitUntil { buildingPickerStore.state.picked.toSet() == setOf(element = building.uuid) }
        onNode(matcher = hasTestTag(testTag = "action_save") and hasAnyAncestor(matcher = hasTestTag(testTag = "building_picker"))).performClick()
        waitUntil { !buildingPickerStore.state.open && store.state.entity?.uuid == building.uuid }

        onNodeWithTag(testTag = "nfc_entity_pick").assertTextEquals(building.name)
        onNodeWithTag(testTag = "nfc_write_tag").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Writing }
        assertEquals(expected = listOf(listOf<NfcRecord>(NfcRecord.Open(entityType = EntityType.BUILDING, entityUuid = building.uuid))), actual = nfcController.written)

        onNodeWithText(text = "nfc_write_cancel").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Idle }
        onNodeWithTag(testTag = "nfc_entity_clear").performClick()
        waitUntil { store.state.entity == null }
        onNodeWithTag(testTag = "nfc_entity_pick").assertTextEquals("nfc_entity_any")
        onNodeWithTag(testTag = "nfc_entity_clear").assertDoesNotExist()
    }

    /** Verifies that opening an account, picked in the account picker and confirmed, is written as a login for the user of that account with a tag secret created by the server. */
    @Test
    fun writeLoginForPickedAccount() = runUITest {
        val nfcController = FakeNfcController(available = true)
        val [store, _, accountPickerStore] = setUpScreen(nfcController = nfcController)
        val user = FakeData.adminUser

        openWriteTab(store = store)
        waitUntil { store.state.kind == NfcRecordKind.OPEN && store.state.entityType == EntityType.ACCOUNT && store.state.loginWritable }
        onNodeWithText(text = "nfc_record_login").assertDoesNotExist()
        waitUntil { accountPickerStore.state.items.any { it.user.uuid == user.uuid } }
        onNodeWithTag(testTag = "nfc_entity_pick").assertTextEquals("nfc_entity_any").performClick()
        waitUntil { accountPickerStore.state.open }
        onNodeWithTag(testTag = "user_row_${accountPickerStore.state.items.indexOfFirst { it.user.uuid == user.uuid }}").performClick()
        waitUntil { accountPickerStore.state.picked.toSet() == setOf(element = user.uuid) }
        onNode(matcher = hasTestTag(testTag = "action_save") and hasAnyAncestor(matcher = hasTestTag(testTag = "user_picker"))).performClick()
        waitUntil { !accountPickerStore.state.open && store.state.entity?.uuid == user.uuid }

        onNodeWithTag(testTag = "nfc_write_tag").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Writing }
        assertEquals(expected = listOf(listOf<NfcRecord>(NfcRecord.Login(userUuid = user.uuid, secret = TAG_SECRET))), actual = nfcController.written)
        waitUntil { store.state.tagSecret == null }
    }

    /** Verifies that a custom link can only be written once it is typed, and is written as a link record. */
    @Test
    fun writeCustomLink() = runUITest {
        val nfcController = FakeNfcController(available = true)
        val [store, _] = setUpScreen(nfcController = nfcController)

        openWriteTab(store = store)
        onNodeWithText(text = "nfc_write_mode_custom").performClick()
        waitUntil { store.state.mode == NfcWriteMode.CUSTOM }
        onNodeWithTag(testTag = "nfc_entity_pick").assertDoesNotExist()
        onNodeWithTag(testTag = "nfc_custom_type").assertDoesNotExist()
        onNodeWithTag(testTag = "nfc_write_tag").assertIsNotEnabled()

        onNodeWithTag(testTag = "nfc_custom_content").performTextInput(text = "https://example.com")
        waitUntil { store.state.content == "https://example.com" }
        onNodeWithTag(testTag = "nfc_write_tag").assertIsEnabled().performClick()
        waitUntil { nfcController.state.value == NfcController.State.Writing }

        assertEquals(expected = listOf(listOf<NfcRecord>(NfcRecord.Raw(format = NfcRecord.Raw.Format.URI, content = "https://example.com"))), actual = nfcController.written)
    }

    /** Verifies that a custom mime record needs its mime type and content, and is written under that type. */
    @Test
    fun writeCustomMime() = runUITest {
        val nfcController = FakeNfcController(available = true)
        val [store, _] = setUpScreen(nfcController = nfcController)

        openWriteTab(store = store)
        onNodeWithText(text = "nfc_write_mode_custom").performClick()
        waitUntil { store.state.mode == NfcWriteMode.CUSTOM }
        onNodeWithText(text = "nfc_tag_content_mime").performClick()
        waitUntil { store.state.format == NfcRecord.Raw.Format.MIME }

        onNodeWithTag(testTag = "nfc_custom_content").performTextInput(text = "Hello")
        waitUntil { store.state.content == "Hello" }
        onNodeWithTag(testTag = "nfc_write_tag").assertIsNotEnabled()

        onNodeWithTag(testTag = "nfc_custom_type").performTextInput(text = "application/example")
        waitUntil { store.state.type == "application/example" }
        onNodeWithTag(testTag = "nfc_write_tag").assertIsEnabled().performClick()
        waitUntil { nfcController.state.value == NfcController.State.Writing }

        assertEquals(
            expected = listOf(listOf<NfcRecord>(NfcRecord.Raw(format = NfcRecord.Raw.Format.MIME, mimeType = "application/example", content = "Hello"))),
            actual = nfcController.written
        )
    }

    /** Verifies that there are no tabs and no write content without the NFC permission, while scanning stays available. */
    @Test
    fun writeWithoutPermission() = runUITest {
        val account = FakeData.account.copy(permissions = FakeData.account.permissions - PermissionType.NFC)
        mockServer.logins = mockServer.logins + (FakeData.credentials to FakeData.authentication.copy(account = account))
        setUpScreen(nfcController = FakeNfcController(available = true), credentials = FakeData.credentials)

        onNodeWithText(text = "nfc_scan_start").assertIsEnabled()
        onNodeWithTag(testTag = "nfc_tabs").assertDoesNotExist()
        onNodeWithTag(testTag = "nfc_write_tag").assertDoesNotExist()
    }

    /** Verifies that the entity chip opens the picker of the selected entity type, for every entity type besides the building. */
    @Test
    fun pickOpensThePickerOfTheEntityType() = runUITest {
        val [store, _] = setUpScreen(nfcController = FakeNfcController(available = true))
        val pickers = mapOf(
            EntityType.EQUIPMENT to "equipment_picker",
            EntityType.MATERIAL to "material_picker",
            EntityType.TASK to "task_picker",
            EntityType.TIME_PUNCH to "time_punch_picker",
            EntityType.USER to "user_picker",
            EntityType.DEVICE_LOCATION to "device_location_picker",
        )

        openWriteTab(store = store)
        pickers.forEach { [entityType, picker] ->
            store.send(action = NfcScreenAction.ChangeEntityType(entityType = entityType))
            waitUntil { store.state.entityType == entityType }
            onNodeWithTag(testTag = "nfc_entity_pick").performClick()
            waitUntil { onAllNodesWithTag(testTag = picker).fetchSemanticsNodes().isNotEmpty() }

            onNode(matcher = hasTestTag(testTag = "action_back") and hasAnyAncestor(matcher = hasTestTag(testTag = picker))).performClick()
            waitUntil { onAllNodesWithTag(testTag = picker).fetchSemanticsNodes().isEmpty() }
        }
    }

    /** Verifies that, while tags can be registered, a read tag shows what it is registered to do and the place it is registered in, and shows it as not registered once its registration is removed. */
    @Test
    fun scanShowsTheRegistration() = runUITest {
        ClientFlags.set { it.copy(registeredCodes = true) }
        val nfcController = FakeNfcController(available = true)
        val [store, _] = setUpScreen(nfcController = nfcController)
        val registeredCodeUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.registeredCodeUseCases
        val registeredCode = RegisteredCode(identifier = "04A1B2", instruction = RegisteredCode.Instruction.CREATE, entityType = EntityType.TIME_PUNCH, latitude = 38.7223, longitude = -9.1393)
        registeredCodeUseCases.registerCode(registeredCode = registeredCode)
        waitUntil { store.state.registrable && store.state.writable }
        onNode(matcher = hasText(text = "nfc_registration") and hasAnyAncestor(matcher = hasTestTag(testTag = "nfc_tag"))).assertExists()
        onNodeWithText(text = "nfc_registration_none").assertDoesNotExist()

        onNodeWithText(text = "nfc_scan_start").performClick()
        waitUntil { nfcController.state.value == NfcController.State.Scanning }
        nfcController.finish(result = NfcController.Result.Read(tag = NfcTag(id = "04A1B2", records = listOf(NfcRecord.Upsert(entityType = EntityType.TIME_PUNCH)))))
        waitUntil { store.state.registeredCode != null }

        listOf("nfc_registration", "nfc_registration_place", "38.7223, -9.1393").forEach {
            onNode(matcher = hasText(text = it) and hasAnyAncestor(matcher = hasTestTag(testTag = "nfc_tag"))).assertExists()
        }
        onNodeWithTag(testTag = "nfc_registration_remove").performScrollTo().performClick()
        waitUntil { store.state.registeredCode == null }

        onNodeWithText(text = "nfc_registration_none").assertExists()
        onNodeWithText(text = "nfc_registration_place").assertDoesNotExist()
        onNodeWithTag(testTag = "nfc_registration_remove").assertDoesNotExist()
    }

    /** Verifies that a read tag registered to open a list, to open one entity or to log in to an account shows its registration. */
    @Test
    fun scanShowsEveryKindOfRegistration() = runUITest {
        ClientFlags.set { it.copy(registeredCodes = true) }
        val nfcController = FakeNfcController(available = true)
        val [store, _] = setUpScreen(nfcController = nfcController)
        val registeredCodeUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.registeredCodeUseCases
        val registeredCodes = listOf(
            RegisteredCode(identifier = "0A", instruction = RegisteredCode.Instruction.OPEN, entityType = EntityType.BUILDING),
            RegisteredCode(identifier = "0B", instruction = RegisteredCode.Instruction.OPEN, entityType = EntityType.BUILDING, entityUuid = FakeData.building.uuid),
            RegisteredCode(identifier = "0C", instruction = RegisteredCode.Instruction.OPEN, entityType = EntityType.ACCOUNT, entityUuid = FakeData.user.uuid),
        )
        registeredCodes.forEach { registeredCodeUseCases.registerCode(registeredCode = it) }
        waitUntil { store.state.registrable && store.state.writable }

        registeredCodes.forEach { registeredCode ->
            onNodeWithText(text = "nfc_scan_start").performClick()
            waitUntil { nfcController.state.value == NfcController.State.Scanning }
            nfcController.finish(result = NfcController.Result.Read(tag = NfcTag(id = registeredCode.identifier, records = emptyList())))
            waitUntil { store.state.registeredCode?.identifier == registeredCode.identifier }
            onNodeWithText(text = "nfc_registration_none").assertDoesNotExist()
            onNodeWithText(text = "nfc_registration_place").assertDoesNotExist()
        }
    }

    /** Verifies that the register switch shows only while tags can be registered, shows the place fields once on, fills them with the location of this device on request and registers the written tag in that place. */
    @Test
    fun writeRegistersTheTag() = runUITest {
        val nfcController = FakeNfcController(available = true)
        val lastKnownLocation = DeviceLocationFix(
            uuid = uuid(),
            provider = "gps",
            fixTime = 1_600_000_000_000,
            deviceTime = 1_600_000_001_000,
            latitude = 41.15,
            longitude = -8.61,
            altitude = null,
            accuracy = 5.0,
            bearing = null,
            speed = null,
        )
        val [store, _] = setUpScreen(
            nfcController = nfcController,
            deviceLocationProvider = AvailableDeviceLocationProvider(),
            permissionManager = GrantingPermissionManager(),
            lastKnownLocation = lastKnownLocation
        )
        val registeredCodeUseCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.registeredCodeUseCases

        openWriteTab(store = store)
        onNodeWithTag(testTag = "nfc_register").assertDoesNotExist()
        ClientFlags.set { it.copy(registeredCodes = true, locationCapture = true) }
        waitUntil { store.state.registrable }
        onNodeWithTag(testTag = "nfc_latitude").assertDoesNotExist()

        store.send(action = NfcScreenAction.ChangeEntityType(entityType = EntityType.TIME_PUNCH))
        onNodeWithText(text = "nfc_record_upsert").performClick()
        waitUntil { store.state.kind == NfcRecordKind.UPSERT }
        onNodeWithTag(testTag = "nfc_register").performScrollTo().performClick()
        waitUntil { store.state.register }
        onNodeWithTag(testTag = "nfc_latitude").performScrollTo().performTextInput(text = "1")
        waitUntil { store.state.latitude == "1" }
        onNodeWithTag(testTag = "nfc_longitude").performScrollTo().performTextInput(text = "2")
        waitUntil { store.state.longitude == "2" }
        onNodeWithTag(testTag = "nfc_use_location").performScrollTo().performClick()
        waitUntil { store.state.latitude == "41.15" && store.state.longitude == "-8.61" }

        onNodeWithTag(testTag = "nfc_write_tag").performScrollTo().performClick()
        waitUntil { nfcController.state.value == NfcController.State.Writing }
        nfcController.finish(result = NfcController.Result.Written(id = "04A1B2", records = nfcController.written.last()))

        val registeredCode = registeredCodeUseCases.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = "04A1B2").first { it != null }
        assertEquals(expected = RegisteredCode.Instruction.CREATE to EntityType.TIME_PUNCH, actual = registeredCode?.instruction to registeredCode?.entityType)
        assertEquals(expected = 41.15 to -8.61, actual = registeredCode?.latitude to registeredCode?.longitude)
    }
}
