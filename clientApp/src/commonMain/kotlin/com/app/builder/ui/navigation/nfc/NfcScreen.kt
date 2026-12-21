package com.app.builder.ui.navigation.nfc

import kotlinx.collections.immutable.toImmutableList
import kotlinx.coroutines.launch
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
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
import com.app.builder.domain.EntityType
import com.app.builder.domain.building.Building
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.material.Material
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.user.User
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalNfcController
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.actionbar.ActionBar
import com.app.builder.ui.component.field.AddressField
import com.app.builder.ui.component.field.BooleanField
import com.app.builder.ui.component.field.ChoiceField
import com.app.builder.ui.component.field.FieldValue
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.component.link.LinkPickerState
import com.app.builder.ui.component.navigation.Navigation
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.devicelocation.LocalDeviceLocationProvider
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.button.Chip
import com.app.builder.ui.core.button.FloatingActionButtonPadding
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.navigation.Tab
import com.app.builder.ui.core.navigation.Tabs
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.building.BuildingItem
import com.app.builder.ui.feature.building.BuildingLinkPicker
import com.app.builder.ui.feature.devicelocation.DeviceLocationItem
import com.app.builder.ui.feature.devicelocation.DeviceLocationLinkPicker
import com.app.builder.ui.feature.devicelocation.NamedDeviceLocation
import com.app.builder.ui.feature.equipment.EquipmentItem
import com.app.builder.ui.feature.equipment.EquipmentLinkPicker
import com.app.builder.ui.feature.material.MaterialItem
import com.app.builder.ui.feature.material.MaterialLinkPicker
import com.app.builder.ui.feature.task.TaskItem
import com.app.builder.ui.feature.task.TaskLinkPicker
import com.app.builder.ui.feature.timepunch.TimePunchItem
import com.app.builder.ui.feature.timepunch.TimePunchLinkPicker
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.feature.user.UserLinkPicker
import com.app.builder.ui.getTranslation
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.permission.LocalPermissionManager
import com.app.builder.ui.permission.Permission
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore
import com.app.builder.ui.core.list.LazyColumn as ListLazyColumn

/**
 * The user-facing NFC Screen. Without NFC on the device it only shows a not supported label. A user that can write tags gets a read tab and a write tab, any other user only the read content.
 * The read content has a button that starts and stops a scan and every value of the last tag read, with a description of what its records do. A scan only reads the tag, without running its instructions.
 * The write content has a button that writes to a tag, and cancels the write in progress, an instruction for this app or a custom record: a link, a text or a payload under a mime type.
 * Changing tab or leaving the screen stops the active session.
 * An instruction opens the list of a type, or one of its items, or creates a time punch or a device location. Opening an account logs in to it: an account can be picked only by a user who can also edit accounts, and writing it first creates a new tag secret for the account, which needs a connection.
 * While tags can be registered, an instruction has a switch that registers the tag it is written to, and one that registers it with the place this device is in. A tag written without the first loses its registration. The read content then shows the registration of the last tag read, with a button that removes it.
 * The outcome of each scan and write shows in a snackbar.
 *
 * @param sessionStore The session store shared by every screen.
 * @param userPickerStore Provides the user picker state and receives its actions.
 * @param accountPickerStore Provides the account picker state and receives its actions, shown with the user list filters.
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
 * @param deviceLocationFiltersStore The device location list filters, shown in the device location picker.
 * @param deviceLocationPickerStore Provides the device location picker state and receives its actions.
 * @param userFiltersStore The user list filters, shown in the user picker.
 * @param store Provides the NFC screen state and receives its actions.
 */
@Composable
fun NfcScreen(
    sessionStore: Store<SessionState, Unit>,
    userPickerStore: Store<LinkPickerState<User, UserItem>, LinkPickerAction>,
    accountPickerStore: Store<LinkPickerState<User, UserItem>, LinkPickerAction>,
    buildingFiltersStore: Store<FiltersState, FiltersAction>,
    buildingPickerStore: Store<LinkPickerState<Building, BuildingItem>, LinkPickerAction>,
    equipmentFiltersStore: Store<FiltersState, FiltersAction>,
    equipmentPickerStore: Store<LinkPickerState<Equipment, EquipmentItem>, LinkPickerAction>,
    materialFiltersStore: Store<FiltersState, FiltersAction>,
    materialPickerStore: Store<LinkPickerState<Material, MaterialItem>, LinkPickerAction>,
    taskFiltersStore: Store<FiltersState, FiltersAction>,
    taskPickerStore: Store<LinkPickerState<TaskItem, TaskItem>, LinkPickerAction>,
    timePunchFiltersStore: Store<FiltersState, FiltersAction>,
    timePunchPickerStore: Store<LinkPickerState<TimePunchItem, TimePunchItem>, LinkPickerAction>,
    deviceLocationFiltersStore: Store<FiltersState, FiltersAction>,
    deviceLocationPickerStore: Store<LinkPickerState<NamedDeviceLocation, DeviceLocationItem>, LinkPickerAction>,
    userFiltersStore: Store<FiltersState, FiltersAction>,
    store: Store<NfcScreenState, NfcScreenAction>,
) {
    val router = LocalRouter.current
    val nfc = LocalNfcController.current
    val permissionManager = LocalPermissionManager.current
    val deviceLocationProvider = LocalDeviceLocationProvider.current
    val coroutineScope = rememberCoroutineScope()
    val typography = LocalTypography.current

    val nfcState by nfc.state.collectAsStateWithLifecycle()
    val state by store.stateFlow.collectAsStateWithLifecycle()

    var snackbarMessage by remember { mutableStateOf<String?>(value = null) }
    val onResult: (NfcController.Result) -> Unit = { result ->
        if (result is NfcController.Result.Read) store.send(action = NfcScreenAction.ChangeTag(tag = result.tag))
        if (result is NfcController.Result.Written) store.send(action = NfcScreenAction.TagWritten(id = result.id, records = result.records))
        snackbarMessage = when (result) {
            is NfcController.Result.Read -> "nfc_tag_read"
            is NfcController.Result.Written -> "nfc_tag_written"
            NfcController.Result.ReadFailed -> "nfc_tag_read_failed"
            NfcController.Result.WriteFailed -> "nfc_tag_write_failed"
        }
    }
    DisposableEffect(key1 = nfc) {
        onDispose { nfc.stop() }
    }
    LaunchedEffect(Unit) { store.send(action = NfcScreenAction.SyncRegisteredCodes) }
    LaunchedEffect(key1 = state.tagSecret, key2 = state.tagSecretMessage) {
        val record = state.record.takeIf { state.tagSecret != null }
        if (record == null && state.tagSecretMessage == null) return@LaunchedEffect
        if (record != null) nfc.write(records = listOf(record), onResult = onResult) else snackbarMessage = state.tagSecretMessage
        store.send(action = NfcScreenAction.ClearTagSecret)
    }

    LaunchedEffect(key1 = state.registrationMessage) {
        val message = state.registrationMessage ?: return@LaunchedEffect
        snackbarMessage = message
        store.send(action = NfcScreenAction.ClearRegistrationMessage)
    }

    val idle = nfcState == NfcController.State.Idle
    val scanning = nfcState == NfcController.State.Scanning
    val writing = nfcState == NfcController.State.Writing
    val tab = if (state.writable) state.tab else NfcTab.READ
    val picked = setOfNotNull(element = state.entity?.uuid)
    val onPicked: (List<Link>) -> Unit = { store.send(action = NfcScreenAction.ChangeEntity(entity = it.firstOrNull())) }

    Screen(
        onBackClick = { router.back(fallback = authenticatedScreen) },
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
        if (!nfc.available) {
            Text(modifier = Modifier.align(alignment = Alignment.Center), text = getTranslation(key = "nfc_not_supported"))
            return@Screen
        }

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
                when (tab) {
                    NfcTab.READ -> {
                        item(key = "scan") {
                            Button(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp),
                                style = ButtonStyle.FILLED,
                                text = getTranslation(key = if (scanning) "nfc_stop" else "nfc_scan_start"),
                                content = { Icon(imageVector = if (scanning) Icons.Default.Stop else Icons.Default.PlayArrow) }
                            ) {
                                if (scanning) nfc.stop() else nfc.read(dispatch = false, onResult = onResult)
                            }
                        }

                        item(key = "tag") {
                            val tag = state.tag
                            Column(modifier = Modifier.fillMaxWidth().testTag(tag = "nfc_tag")) {
                                Text(
                                    modifier = Modifier.padding(start = 16.dp, top = 16.dp, end = 16.dp),
                                    text = getTranslation(key = "nfc_tag"),
                                    fontWeight = FontWeight.Bold
                                )
                                FieldValue(label = "nfc_tag_description", value = tag?.description())
                                FieldValue(label = "nfc_tag_id", value = tag?.id)
                                FieldValue(label = "nfc_tag_technologies", value = tag?.technologies?.joinToString(separator = ", "))
                                FieldValue(label = "nfc_tag_size", value = tag?.size?.toString())
                                FieldValue(
                                    label = "nfc_tag_writable",
                                    value = tag?.writable?.let { getTranslation(key = if (it) "nfc_tag_yes" else "nfc_tag_no") }
                                )
                                FieldValue(
                                    label = "nfc_tag_protected",
                                    value = tag?.passwordProtected?.let { getTranslation(key = if (it) "nfc_tag_yes" else "nfc_tag_no") }
                                )
                                FieldValue(
                                    label = "nfc_tag_contents",
                                    value = tag?.contents?.map { "${getTranslation(key = it.translationKey)}: ${it.value}" }?.joinToString(separator = "\n")
                                )
                                if (state.registrable) {
                                    val registeredCode = state.registeredCode
                                    FieldValue(
                                        label = "nfc_registration",
                                        value = when {
                                            tag == null -> null
                                            registeredCode == null -> getTranslation(key = "nfc_registration_none")
                                            else -> registeredCode.description()
                                        }
                                    )
                                    if (registeredCode?.latitude != null && registeredCode.longitude != null) FieldValue(
                                        label = "nfc_registration_place",
                                        value = "${registeredCode.latitude}, ${registeredCode.longitude}"
                                    )
                                    if (state.registrationRemovable) Button(
                                        modifier = Modifier
                                            .padding(horizontal = 16.dp, vertical = 4.dp)
                                            .testTag(tag = "nfc_registration_remove"),
                                        style = ButtonStyle.TEXT,
                                        text = getTranslation(key = "nfc_registration_remove"),
                                        content = { Icon(imageVector = Icons.Default.Close) }
                                    ) {
                                        store.send(action = NfcScreenAction.RemoveRegistration)
                                    }
                                }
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
                                        selected = state.entityType.nfcTranslationKey,
                                        options = state.entityTypes.map { it.nfcTranslationKey }.toImmutableList(),
                                        editing = idle,
                                        onSelect = { key -> state.entityTypes.firstOrNull { it.nfcTranslationKey == key }?.let { store.send(action = NfcScreenAction.ChangeEntityType(entityType = it)) } },
                                        maxSegments = 0,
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
                                                        EntityType.USER -> userPickerStore.send(action = action)
                                                        EntityType.ACCOUNT -> accountPickerStore.send(action = action)
                                                        EntityType.BUILDING -> buildingPickerStore.send(action = action)
                                                        EntityType.EQUIPMENT -> equipmentPickerStore.send(action = action)
                                                        EntityType.MATERIAL -> materialPickerStore.send(action = action)
                                                        EntityType.TASK -> taskPickerStore.send(action = action)
                                                        EntityType.TIME_PUNCH -> timePunchPickerStore.send(action = action)
                                                        EntityType.DEVICE_LOCATION -> deviceLocationPickerStore.send(action = action)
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
                                    if (state.registrable) {
                                        BooleanField(
                                            modifier = Modifier.testTag(tag = "nfc_register"),
                                            label = "nfc_register",
                                            checked = state.register,
                                            editing = idle,
                                            onCheckedChange = { store.send(action = NfcScreenAction.ChangeRegister(register = it)) },
                                        )
                                        if (state.register) AddressField(
                                            editing = idle,
                                            latitudeLabel = "nfc_latitude",
                                            latitude = state.latitude,
                                            onLatitudeChange = { store.send(action = NfcScreenAction.ChangeLatitude(latitude = it)) },
                                            latitudeError = state.latitudeError,
                                            longitudeLabel = "nfc_longitude",
                                            longitude = state.longitude,
                                            onLongitudeChange = { store.send(action = NfcScreenAction.ChangeLongitude(longitude = it)) },
                                            longitudeError = state.longitudeError,
                                            useLocationLabel = "nfc_use_location",
                                            onUseLocationClick = if (deviceLocationProvider.available) {
                                                {
                                                    coroutineScope.launch {
                                                        val granted = permissionManager.grantPermission(permission = Permission.LOCATION)
                                                        store.send(action = if (granted) NfcScreenAction.UseLocation else NfcScreenAction.LocationPermissionDenied)
                                                    }
                                                }
                                            } else null,
                                        )
                                    }
                                }
                            }
                            Button(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 16.dp, vertical = 8.dp)
                                    .testTag(tag = "nfc_write_tag"),
                                style = ButtonStyle.FILLED,
                                enabled = writing || (idle && state.writeReady),
                                text = getTranslation(key = if (writing) "nfc_write_cancel" else "nfc_write_tag"),
                                content = { Icon(imageVector = if (writing) Icons.Default.Close else Icons.AutoMirrored.Filled.Send) }
                            ) {
                                when {
                                    writing -> nfc.stop()
                                    state.login -> store.send(action = NfcScreenAction.CreateTagSecret)
                                    else -> state.record?.let { nfc.write(records = listOf(it), onResult = onResult) }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    UserLinkPicker(store = userPickerStore, filtersStore = userFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    UserLinkPicker(store = accountPickerStore, filtersStore = userFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    BuildingLinkPicker(store = buildingPickerStore, filtersStore = buildingFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    EquipmentLinkPicker(store = equipmentPickerStore, filtersStore = equipmentFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    MaterialLinkPicker(store = materialPickerStore, filtersStore = materialFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    TaskLinkPicker(store = taskPickerStore, filtersStore = taskFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    TimePunchLinkPicker(store = timePunchPickerStore, filtersStore = timePunchFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
    DeviceLocationLinkPicker(store = deviceLocationPickerStore, filtersStore = deviceLocationFiltersStore, title = "nfc_pick_entity", onConfirm = onPicked)
}

/**
 * Describes what the instruction of this registered code does.
 *
 * @return The description.
 */
@Composable
private fun RegisteredCode.description(): String = when {
    login -> getTranslation(key = "nfc_tag_action_login")
    instruction == RegisteredCode.Instruction.CREATE -> getTranslation(key = "nfc_tag_action_upsert", args = arrayOf(getTranslation(key = entityType.nfcTranslationKey)))
    else -> getTranslation(
        key = if (entityUuid == null) "nfc_tag_action_open_list" else "nfc_tag_action_open",
        args = arrayOf(getTranslation(key = entityType.nfcTranslationKey))
    )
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
                args = arrayOf(getTranslation(key = record.entityType.nfcTranslationKey))
            )

            is NfcRecord.Login -> getTranslation(key = "nfc_tag_action_login")
            is NfcRecord.Upsert -> getTranslation(key = "nfc_tag_action_upsert", args = arrayOf(getTranslation(key = record.entityType.nfcTranslationKey)))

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

/** The translation key of the entity type's name on the NFC screen. */
private val EntityType.nfcTranslationKey: String
    get() = when (this) {
        EntityType.CLIENT_FLAG -> "nfc_entity_type_client_flag"
        EntityType.CLIENT_CONFIG -> "nfc_entity_type_client_config"
        EntityType.SERVER_FLAG -> "nfc_entity_type_server_flag"
        EntityType.SERVER_CONFIG -> "nfc_entity_type_server_config"
        EntityType.REGISTRY -> "nfc_entity_type_registry"
        EntityType.NOTIFICATION -> "nfc_entity_type_notification"
        EntityType.TRANSLATION -> "nfc_entity_type_translation"
        EntityType.ACCOUNT -> "nfc_entity_type_account"
        EntityType.ROLE -> "nfc_entity_type_role"
        EntityType.USER -> "nfc_entity_type_user"
        EntityType.DEVICE_LOCATION -> "nfc_entity_type_device_location"
        EntityType.REGISTERED_CODE -> "nfc_entity_type_registered_code"
        EntityType.TASK -> "nfc_entity_type_task"
        EntityType.TIME_PUNCH -> "nfc_entity_type_time_punch"
        EntityType.FILE -> "nfc_entity_type_file"
        EntityType.EQUIPMENT -> "nfc_entity_type_equipment"
        EntityType.BUILDING -> "nfc_entity_type_building"
        EntityType.BUILDING_EQUIPMENT -> "nfc_entity_type_building_equipment"
        EntityType.MATERIAL -> "nfc_entity_type_material"
        EntityType.BUILDING_MATERIAL -> "nfc_entity_type_building_material"
        EntityType.BUILDING_USER -> "nfc_entity_type_building_user"
        EntityType.EQUIPMENT_USER -> "nfc_entity_type_equipment_user"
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
    get() = when (this) {
        NfcRecord.Raw.Format.URI -> "nfc_tag_content_uri"
        NfcRecord.Raw.Format.TEXT -> "nfc_tag_content_text"
        NfcRecord.Raw.Format.MIME -> "nfc_tag_content_mime"
    }

@PreviewLightDark
@Composable
private fun NfcScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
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
            "nfc_entity_type_building" to "Buildings"
        )
    )
    NfcScreen(
        sessionStore = previewStore(initialState = SessionState()),
        userPickerStore = previewStore(initialState = LinkPickerState()),
        accountPickerStore = previewStore(initialState = LinkPickerState()),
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
        deviceLocationFiltersStore = previewStore(initialState = FiltersState()),
        deviceLocationPickerStore = previewStore(initialState = LinkPickerState()),
        userFiltersStore = previewStore(initialState = FiltersState()),
        store = previewStore(initialState = NfcScreenState(writable = true, entityType = EntityType.BUILDING, entity = Link(uuid = uuid(), name = "Headquarters"))),
    )
}
