package com.app.builder.ui.navigation.nfc

import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Nfc
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.nfc.NfcContent
import com.app.builder.core.nfc.NfcController
import com.app.builder.core.nfc.NfcRecord
import com.app.builder.core.nfc.NfcTag
import com.app.builder.core.security.uuid
import com.app.builder.domain.Building
import com.app.builder.domain.EntityType
import com.app.builder.domain.Equipment
import com.app.builder.domain.Material
import com.app.builder.domain.Task
import com.app.builder.domain.User
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalNfcController
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.building.BuildingLinkPicker
import com.app.builder.ui.component.equipment.EquipmentLinkPicker
import com.app.builder.ui.component.field.ChoiceField
import com.app.builder.ui.component.field.FieldValue
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.list.BuildingItem
import com.app.builder.ui.component.list.EquipmentItem
import com.app.builder.ui.component.list.MaterialItem
import com.app.builder.ui.component.list.TaskItem
import com.app.builder.ui.component.list.TimePunchItem
import com.app.builder.ui.component.list.UserItem
import com.app.builder.ui.component.material.MaterialLinkPicker
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.component.task.TaskLinkPicker
import com.app.builder.ui.component.timepunch.NamedTimePunch
import com.app.builder.ui.component.timepunch.TimePunchLinkPicker
import com.app.builder.ui.component.user.UserLinkPicker
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonGroup
import com.app.builder.ui.core.button.ButtonGroupItem
import com.app.builder.ui.core.button.ButtonGroupVariant
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.button.Chip
import com.app.builder.ui.core.button.FloatingActionButtonPadding
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.navigation.Tab
import com.app.builder.ui.core.navigation.Tabs
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.core.progress.ProgressIndicator
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore
import com.app.builder.ui.core.list.LazyColumn as ListLazyColumn

/**
 * The user-facing NFC Screen. A user that can write tags gets a read tab and a write tab, any other user only the read content.
 * The read content shows the state of the NFC session, the scan controls and every value of the last tag read, with a description of what its records do. A scan only reads the tag, without running its instructions.
 * The write content shows the state of the NFC session and writes to a tag an instruction for this app or a custom record: a link, a text or a payload under a mime type.
 * Scanning and writing are exclusive: each can only be started while the session is idle, and changing tab or leaving the screen stops the active session.
 * The outcome of each scan and write shows in a snackbar.
 *
 * @param sessionStore The session store shared by every screen.
 * @param buildingFiltersStore The building list filters, shown in the building picker.
 * @param buildingPickerStore Provides the building picker state and receives its actions.
 * @param equipmentFiltersStore The equipment list filters, shown in the equipment picker.
 * @param equipmentPickerStore Provides the equipment picker state and receives its actions.
 * @param materialFiltersStore The material list filters, shown in the material picker.
 * @param materialPickerStore Provides the material picker state and receives its actions.
 * @param taskFiltersStore The task list filters, shown in the task picker.
 * @param taskPickerStore Provides the task picker state and receives its actions.
 * @param timePunchFiltersStore The time punch list filters, shown in the time punch picker.
 * @param timePunchPickerStore Provides the time punch picker state and receives its actions.
 * @param userFiltersStore The user list filters, shown in the user picker.
 * @param userPickerStore Provides the user picker state and receives its actions.
 * @param store Provides the NFC screen state and receives its actions.
 */
@Composable
fun NfcScreen(
    sessionStore: Store<SessionState, Unit>,
    buildingFiltersStore: Store<FiltersState, FiltersAction>,
    buildingPickerStore: Store<LinkPickerState<Building, BuildingItem>, LinkPickerAction>,
    equipmentFiltersStore: Store<FiltersState, FiltersAction>,
    equipmentPickerStore: Store<LinkPickerState<Equipment, EquipmentItem>, LinkPickerAction>,
    materialFiltersStore: Store<FiltersState, FiltersAction>,
    materialPickerStore: Store<LinkPickerState<Material, MaterialItem>, LinkPickerAction>,
    taskFiltersStore: Store<FiltersState, FiltersAction>,
    taskPickerStore: Store<LinkPickerState<Task, TaskItem>, LinkPickerAction>,
    timePunchFiltersStore: Store<FiltersState, FiltersAction>,
    timePunchPickerStore: Store<LinkPickerState<NamedTimePunch, TimePunchItem>, LinkPickerAction>,
    userFiltersStore: Store<FiltersState, FiltersAction>,
    userPickerStore: Store<LinkPickerState<User, UserItem>, LinkPickerAction>,
    store: Store<NfcScreenState, NfcScreenAction>,
) {
    val router = LocalRouter.current
    val nfc = LocalNfcController.current
    val typography = LocalTypography.current

    val nfcState by nfc.state.collectAsStateWithLifecycle()
    val state by store.stateFlow.collectAsStateWithLifecycle()

    var snackbarMessage by remember { mutableStateOf<String?>(value = null) }
    val onResult: (NfcController.Result) -> Unit = { result ->
        if (result is NfcController.Result.Read) store.send(action = NfcScreenAction.ChangeTag(tag = result.tag))
        snackbarMessage = when (result) {
            is NfcController.Result.Read -> if (result.tag.records.all { it is NfcRecord.Raw }) "nfc_tag_empty" else "nfc_tag_read"
            is NfcController.Result.Written -> "nfc_tag_written"
            NfcController.Result.ReadFailed -> "nfc_tag_read_failed"
            NfcController.Result.WriteFailed -> "nfc_tag_write_failed"
        }
    }
    DisposableEffect(key1 = nfc) {
        onDispose { nfc.stop() }
    }

    val available = nfc.available
    val idle = nfcState == NfcController.State.Idle
    val tab = if (state.writable) state.tab else NfcTab.READ
    val picked = setOfNotNull(element = state.entity?.uuid)
    val onPicked: (List<Link>) -> Unit = { store.send(action = NfcScreenAction.ChangeEntity(entity = it.firstOrNull())) }

    Screen(
        onBackClick = { router.navigate(screen = Screen.Home, option = Router.NavOption.CLEAR) },
        topBar = { ActionBar(sessionStore = sessionStore) },
        bottomBar = { Navigation(sessionStore = sessionStore, selected = NavigationRoute.NFC) },
        snackbarHost = {
            snackbarMessage?.let {
                Snackbar(
                    modifier = Modifier.testTag(tag = "nfc_result"),
                    message = getTranslation(key = it),
                    onDismiss = { snackbarMessage = null }
                )
            }
        }
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            if (state.writable) Tabs(
                modifier = Modifier.testTag(tag = "nfc_tabs"),
                selectedTabIndex = NfcTab.entries.indexOf(element = tab),
                items = NfcTab.entries.map { entry ->
                    Tab(
                        text = getTranslation(key = entry.translationKey),
                        onClick = {
                            if (entry != tab) {
                                nfc.stop()
                                store.send(action = NfcScreenAction.ChangeTab(tab = entry))
                            }
                        }
                    )
                }.toImmutableList()
            )
            ListLazyColumn(
                modifier = Modifier.fillMaxWidth().weight(weight = 1f),
                contentPadding = FloatingActionButtonPadding
            ) {
                item(key = "status") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(all = 16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(space = 12.dp)
                    ) {
                        Icon(imageVector = if (available) Icons.Default.Nfc else Icons.Default.Block)
                        Text(
                            modifier = Modifier.weight(weight = 1f).testTag(tag = "nfc_status"),
                            text = getTranslation(
                                key = when {
                                    !available -> "nfc_status_unavailable"
                                    nfcState == NfcController.State.Scanning -> "nfc_scan_tag"
                                    nfcState == NfcController.State.Writing -> "nfc_status_writing"
                                    else -> "nfc_status_idle"
                                }
                            )
                        )
                        if (!idle) ProgressIndicator(modifier = Modifier.size(size = 16.dp))
                    }
                }

                when (tab) {
                    NfcTab.READ -> {
                        item(key = "scan") {
                            ButtonGroup(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                                variant = ButtonGroupVariant.STANDARD,
                                items = persistentListOf(
                                    ButtonGroupItem(
                                        enabled = available && idle,
                                        text = getTranslation(key = "nfc_scan_start"),
                                        icon = Icons.Default.PlayArrow,
                                        onClick = { nfc.read(dispatch = false, onResult = onResult) }
                                    ),
                                    ButtonGroupItem(
                                        enabled = nfcState == NfcController.State.Scanning,
                                        text = getTranslation(key = "nfc_stop"),
                                        icon = Icons.Default.Stop,
                                        onClick = { nfc.stop() }
                                    )
                                )
                            )
                        }

                        item(key = "tag") {
                            val tag = state.tag
                            Column(modifier = Modifier.fillMaxWidth().testTag(tag = "nfc_tag")) {
                                Text(
                                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
                                    text = getTranslation(key = "nfc_tag"),
                                    fontWeight = FontWeight.Bold
                                )
                                FieldValue(label = "nfc_tag_description", value = tag?.description(), selectable = true)
                                FieldValue(label = "nfc_tag_id", value = tag?.id, selectable = true)
                                FieldValue(label = "nfc_tag_technologies", value = tag?.technologies?.joinToString(separator = ", "), selectable = true)
                                FieldValue(label = "nfc_tag_size", value = tag?.size?.toString(), selectable = true)
                                FieldValue(
                                    label = "nfc_tag_writable",
                                    value = tag?.writable?.let { getTranslation(key = if (it) "nfc_tag_yes" else "nfc_tag_no") },
                                    selectable = true
                                )
                                FieldValue(
                                    label = "nfc_tag_protected",
                                    value = tag?.passwordProtected?.let { getTranslation(key = if (it) "nfc_tag_yes" else "nfc_tag_no") },
                                    selectable = true
                                )
                                FieldValue(
                                    label = "nfc_tag_contents",
                                    value = tag?.contents?.map { "${getTranslation(key = it.translationKey)}: ${it.value}" }?.joinToString(separator = "\n"),
                                    selectable = true
                                )
                            }
                        }
                    }

                    NfcTab.WRITE -> item(key = "write") {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            ChoiceField(
                                label = "nfc_write_mode",
                                selected = state.mode.translationKey,
                                options = NfcWriteMode.entries.map { it.translationKey }.toImmutableList(),
                                editing = idle,
                                onSelect = { key -> NfcWriteMode.entries.firstOrNull { it.translationKey == key }?.let { store.send(action = NfcScreenAction.ChangeMode(mode = it)) } },
                            )
                            when (state.mode) {
                                NfcWriteMode.CUSTOM -> {
                                    val custom = state.record as? NfcRecord.Raw
                                    ChoiceField(
                                        label = "nfc_custom_format",
                                        selected = state.format.translationKey,
                                        options = NfcRecord.Raw.Format.entries.map { it.translationKey }.toImmutableList(),
                                        editing = idle,
                                        onSelect = { key -> NfcRecord.Raw.Format.entries.firstOrNull { it.translationKey == key }?.let { store.send(action = NfcScreenAction.ChangeFormat(format = it)) } },
                                    )
                                    if (state.format == NfcRecord.Raw.Format.MIME) TextField(
                                        modifier = Modifier.testTag(tag = "nfc_custom_type"),
                                        label = "nfc_custom_type",
                                        value = state.type,
                                        editing = true,
                                        enabled = idle,
                                        onValueChange = { store.send(action = NfcScreenAction.ChangeType(type = it)) },
                                        isError = state.type.isNotBlank() && custom?.mimeTypeValid == false
                                    )
                                    TextField(
                                        modifier = Modifier.testTag(tag = "nfc_custom_content"),
                                        label = "nfc_custom_content",
                                        value = state.content,
                                        editing = true,
                                        enabled = idle,
                                        onValueChange = { store.send(action = NfcScreenAction.ChangeContent(content = it)) },
                                        maxLines = 5,
                                        isError = state.content.isNotBlank() && custom?.contentValid == false
                                    )
                                }

                                NfcWriteMode.INSTRUCTION -> {
                                    ChoiceField(
                                        label = "nfc_record",
                                        selected = state.kind.translationKey,
                                        options = NfcRecordKind.entries.map { it.translationKey }.toImmutableList(),
                                        editing = idle,
                                        onSelect = { key -> NfcRecordKind.entries.firstOrNull { it.translationKey == key }?.let { store.send(action = NfcScreenAction.ChangeKind(kind = it)) } },
                                    )
                                    ChoiceField(
                                        label = "nfc_entity_type",
                                        selected = state.entityType.translationKey,
                                        options = NfcScreenState.entityTypes.map { it.translationKey }.toImmutableList(),
                                        editing = idle,
                                        onSelect = { key -> NfcScreenState.entityTypes.firstOrNull { it.translationKey == key }?.let { store.send(action = NfcScreenAction.ChangeEntityType(entityType = it)) } },
                                    )
                                    if (state.entityPickable) Column(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(horizontal = 16.dp, vertical = 8.dp),
                                        verticalArrangement = Arrangement.spacedBy(space = 4.dp),
                                    ) {
                                        Text(
                                            text = getTranslation(key = "nfc_entity"),
                                            maxLines = 1,
                                            style = typography.labelMedium
                                        )
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(space = 8.dp)
                                        ) {
                                            Chip(
                                                modifier = Modifier.testTag(tag = "nfc_entity_pick"),
                                                enabled = idle,
                                                text = state.entity?.name ?: getTranslation(key = "nfc_entity_any"),
                                                onClick = {
                                                    val action = LinkPickerAction.Open(picked = picked)
                                                    when (state.entityType) {
                                                        EntityType.BUILDING -> buildingPickerStore.send(action = action)
                                                        EntityType.EQUIPMENT -> equipmentPickerStore.send(action = action)
                                                        EntityType.MATERIAL -> materialPickerStore.send(action = action)
                                                        EntityType.TASK -> taskPickerStore.send(action = action)
                                                        EntityType.TIME_PUNCH -> timePunchPickerStore.send(action = action)
                                                        EntityType.USER -> userPickerStore.send(action = action)
                                                        else -> Unit
                                                    }
                                                }
                                            )
                                            if (state.entity != null) Button(
                                                modifier = Modifier.testTag(tag = "nfc_entity_clear"),
                                                style = ButtonStyle.TEXT,
                                                enabled = idle,
                                                text = getTranslation(key = "nfc_entity_clear"),
                                                content = { Icon(imageVector = Icons.Default.Close) }
                                            ) {
                                                store.send(action = NfcScreenAction.ChangeEntity(entity = null))
                                            }
                                        }
                                    }
                                }
                            }
                            Row(
                                modifier = Modifier.padding(start = 16.dp, top = 8.dp, end = 16.dp),
                                horizontalArrangement = Arrangement.spacedBy(space = 12.dp)
                            ) {
                                Button(
                                    modifier = Modifier.testTag(tag = "nfc_write_tag"),
                                    style = ButtonStyle.FILLED,
                                    enabled = available && idle && state.writeReady,
                                    text = getTranslation(key = "nfc_write_tag"),
                                    content = { Icon(imageVector = Icons.AutoMirrored.Filled.Send) }
                                ) {
                                    nfc.write(records = listOf(state.record), onResult = onResult)
                                }
                                if (nfcState == NfcController.State.Writing) Button(
                                    modifier = Modifier.testTag(tag = "nfc_write_cancel"),
                                    style = ButtonStyle.TEXT,
                                    text = getTranslation(key = "nfc_write_cancel"),
                                    content = { Icon(imageVector = Icons.Default.Close) }
                                ) {
                                    nfc.stop()
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    BuildingLinkPicker(store = buildingPickerStore, filtersStore = buildingFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    EquipmentLinkPicker(store = equipmentPickerStore, filtersStore = equipmentFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    MaterialLinkPicker(store = materialPickerStore, filtersStore = materialFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    TaskLinkPicker(store = taskPickerStore, filtersStore = taskFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    TimePunchLinkPicker(store = timePunchPickerStore, filtersStore = timePunchFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    UserLinkPicker(store = userPickerStore, filtersStore = userFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
}

/**
 * Describes what the records of this tag do, one line per record this app recognizes, followed by a line for the records it does not recognize.
 *
 * @return The description, or an empty string for a tag without records.
 */
@Composable
private fun NfcTag.description(): String {
    val recognized = records.map { record ->
        when (record) {
            is NfcRecord.Open -> getTranslation(
                key = if (record.entityUuid == null) "nfc_tag_action_open_list" else "nfc_tag_action_open",
                args = arrayOf(getTranslation(key = record.entityType.translationKey))
            )

            is NfcRecord.Upsert -> getTranslation(key = "nfc_tag_action_upsert", args = arrayOf(getTranslation(key = record.entityType.translationKey)))

            is NfcRecord.Raw -> when (record.format) {
                NfcRecord.Raw.Format.URI -> getTranslation(key = "nfc_tag_action_uri")
                NfcRecord.Raw.Format.TEXT -> getTranslation(key = "nfc_tag_action_text")
                NfcRecord.Raw.Format.MIME -> getTranslation(key = "nfc_tag_action_mime", args = arrayOf(record.mimeType))
            }
        }
    }
    val unrecognized = if (contents.size > records.size) listOf(getTranslation(key = "nfc_tag_action_unknown")) else emptyList()
    return (recognized + unrecognized).joinToString(separator = "\n")
}

/** The translation key of the content's type for a text or a URI record, the type of the record otherwise. */
private val NfcContent.translationKey: String
    get() = when (type) {
        "text" -> "nfc_tag_content_text"
        "uri" -> "nfc_tag_content_uri"
        else -> type
    }

/** The translation key of the format's label. */
private val NfcRecord.Raw.Format.translationKey: String
    get() = "nfc_tag_content_${name.lowercase()}"

/** The translation key of the entity type's label. */
private val EntityType.translationKey: String
    get() = "navigation_${name.lowercase()}"

@PreviewLightDark
@Composable
private fun NfcScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "nfc_status_unavailable" to "NFC is not available on this device.",
            "nfc_scan" to "Read",
            "nfc_scan_start" to "Start scan",
            "nfc_stop" to "Stop",
            "nfc_write" to "Write",
            "nfc_write_mode" to "What to write",
            "nfc_write_mode_instruction" to "Instruction",
            "nfc_write_mode_custom" to "Custom",
            "nfc_record" to "Action",
            "nfc_record_open" to "Open",
            "nfc_record_upsert" to "Create",
            "nfc_entity_type" to "Type",
            "nfc_entity" to "Item",
            "nfc_entity_clear" to "Clear",
            "nfc_write_tag" to "Write tag",
            "navigation_building" to "Buildings"
        )
    )
    NfcScreen(
        sessionStore = previewStore(initialState = SessionState()),
        buildingFiltersStore = previewStore(initialState = FiltersState()),
        buildingPickerStore = previewStore(initialState = LinkPickerState()),
        equipmentFiltersStore = previewStore(initialState = FiltersState()),
        equipmentPickerStore = previewStore(initialState = LinkPickerState()),
        materialFiltersStore = previewStore(initialState = FiltersState()),
        materialPickerStore = previewStore(initialState = LinkPickerState()),
        taskFiltersStore = previewStore(initialState = FiltersState()),
        taskPickerStore = previewStore(initialState = LinkPickerState()),
        timePunchFiltersStore = previewStore(initialState = FiltersState()),
        timePunchPickerStore = previewStore(initialState = LinkPickerState()),
        userFiltersStore = previewStore(initialState = FiltersState()),
        userPickerStore = previewStore(initialState = LinkPickerState()),
        store = previewStore(initialState = NfcScreenState(writable = true, entityType = EntityType.BUILDING, entity = Link(uuid = uuid(), name = "Headquarters"))),
    )
}
