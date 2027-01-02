package com.app.builder.ui.navigation.configs

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import com.app.builder.App
import com.app.builder.Configs
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.kotlin.isHttpsUri
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.serializer.decodeFromJson
import com.app.builder.data.serializer.encodeToJson
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.config.ConfigUseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.ui.feature.config.ConfigItem
import com.app.builder.ui.feature.config.ConfigValue
import com.app.builder.ui.store.Store

/**
 * Store backing the config screen.
 *
 * @param state The initial [ConfigsScreenState].
 * @property configUseCases The use cases used to persist and sync flags/configs.
 * @property authenticationUseCases The use cases used to observe the current user and their permissions.
 */
class ConfigsScreenStore(
    state: ConfigsScreenState,
    private val configUseCases: ConfigUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
): Store<ConfigsScreenState, ConfigsScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: ConfigsScreenState, action: ConfigsScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is ConfigsScreenAction.UpdateValue -> updateValue(action = action)
            is ConfigsScreenAction.SelectKind -> selectKind(state = state, action = action)
            is ConfigsScreenAction.SelectFlag -> selectFlag(state = state, action = action)
            is ConfigsScreenAction.Search -> updateState { it.copy(search = action.search) }
            ConfigsScreenAction.Sync -> sync()
        }
    }

    /**
     * Observes the current user's permissions and loads one section per config type when they can read configs, editable when they can write them.
     * Also observes the client and server flags and configs, and refreshes their sections as they change.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        authenticationUseCases.observeCurrentAccount().observe(id = "current_account") { account ->
            account ?: return@observe

            val editable = account.hasPermission(permissionType = PermissionType.CONFIG, action = PermissionAction.EDIT)
            val sections = ConfigType.entries
                .takeIf { account.hasPermission(permissionType = PermissionType.CONFIG, action = PermissionAction.READ) }
                .orEmpty()
                .map { ConfigSection(configType = it, items = load(configType = it), editable = editable) }
                .toPersistentList()
            updateState { it.copy(sections = sections) }

            Telemetry.info(tag = TAG, message = "Loaded ${sections.size} sections")
        }

        ClientFlags.flow.observe(id = "client_flags") { flags ->
            val items = flags.toConfigItems(configType = ConfigType.CLIENT_FLAG, map = Configs.clientFlags) { ConfigValue.Toggle(value = it.boolean) }
            updateState { it.refreshItems(configType = ConfigType.CLIENT_FLAG, items = items) }
        }

        ClientConfigs.flow.observe(id = "client_configs") { configs ->
            val items = configs.toConfigItems(configType = ConfigType.CLIENT_CONFIG, map = Configs.clientConfigs) { ConfigValue.Form(value = it.content) }
            updateState { it.refreshItems(configType = ConfigType.CLIENT_CONFIG, items = items) }
        }

        ServerFlags.flow.observe(id = "server_flags") { flags ->
            val items = flags.toConfigItems(configType = ConfigType.SERVER_FLAG, map = Configs.serverFlags) { ConfigValue.Toggle(value = it.boolean) }
            updateState { it.refreshItems(configType = ConfigType.SERVER_FLAG, items = items) }
        }

        ServerConfigs.flow.observe(id = "server_configs") { configs ->
            val items = configs.toConfigItems(configType = ConfigType.SERVER_CONFIG, map = Configs.serverConfigs) { ConfigValue.Form(value = it.content) }
            updateState { it.refreshItems(configType = ConfigType.SERVER_CONFIG, items = items) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Selects the section of the chosen side, keeping the selected kind.
     *
     * @param state State holding the selected config type.
     * @param action Action holding the chosen side.
     * @return The [Job] representing this execution.
     */
    private fun selectKind(state: ConfigsScreenState, action: ConfigsScreenAction.SelectKind): Job = launch(id = "selectKind") {
        updateState { it.copy(selected = ConfigType.of(server = action.kind, flag = state.selected.flag)) }
    }

    /**
     * Selects the section of the chosen kind on the selected side.
     *
     * @param state State holding the selected config type.
     * @param action Action holding the chosen kind.
     * @return The [Job] representing this execution.
     */
    private fun selectFlag(state: ConfigsScreenState, action: ConfigsScreenAction.SelectFlag): Job = launch(id = "selectFlag") {
        updateState { it.copy(selected = ConfigType.of(server = state.selected.server, flag = action.flag)) }
    }

    /**
     * Loads the config items matching [configType].
     *
     * @param configType The config type to load.
     * @return The entries of that config type, empty when they could not be read.
     */
    private fun load(configType: ConfigType): ImmutableList<ConfigItem> = when (configType) {
        ConfigType.CLIENT_FLAG -> ClientFlags.value.toConfigItems(configType = ConfigType.CLIENT_FLAG, map = Configs.clientFlags) { ConfigValue.Toggle(value = it.boolean) }
        ConfigType.CLIENT_CONFIG -> ClientConfigs.value.toConfigItems(configType = ConfigType.CLIENT_CONFIG, map = Configs.clientConfigs) { ConfigValue.Form(value = it.content) }
        ConfigType.SERVER_FLAG -> ServerFlags.value.toConfigItems(configType = ConfigType.SERVER_FLAG, map = Configs.serverFlags) { ConfigValue.Toggle(value = it.boolean) }
        ConfigType.SERVER_CONFIG -> ServerConfigs.value.toConfigItems(configType = ConfigType.SERVER_CONFIG, map = Configs.serverConfigs) { ConfigValue.Form(value = it.content) }
    }.toPersistentList()

    /**
     * Applies the new value to its entry and marks it pending, then, once no further change to its section arrives, persists the whole section with every value it holds.
     * The section is not persisted while one of its values is not [persistable].
     *
     * @param action The [ConfigsScreenAction.UpdateValue] action.
     * @return The [Job] persisting the section, or `null` when nothing is persisted.
     */
    private fun updateValue(action: ConfigsScreenAction.UpdateValue): Job? {
        Telemetry.info(tag = TAG, message = "Update Value")

        val persistable = action.item.copy(value = action.value).persistable
        val updated = updateState { current ->
            val items = current.editableItems(configType = action.configType) ?: return@updateState current
            current.withItems(
                configType = action.configType,
                items = items.map { if (it.uuid == action.item.uuid) it.copy(pending = persistable, value = action.value) else it }.toPersistentList()
            )
        }
        val items = updated.editableItems(configType = action.configType)
            ?: return null.also { Telemetry.info(tag = TAG, message = "No editable ${action.configType} section to update") }
        if (!items.all { it.persistable }) return null.also { Telemetry.info(tag = TAG, message = "Waiting for valid values before persisting") }

        return launch(id = "persist-${action.configType}", replace = true) {
            delay(timeMillis = ClientConfigs.value.inputDebounceMillis)

            when (action.configType) {
                ConfigType.CLIENT_FLAG -> items.toConfig<ClientFlags>()?.let { configUseCases.updateFeatureFlags(flags = it) }
                ConfigType.CLIENT_CONFIG -> items.toConfig<ClientConfigs>()?.let { configUseCases.updateConfigs(configs = it) }
                ConfigType.SERVER_FLAG -> items.toConfig<ServerFlags>()?.let { configUseCases.updateServerFeatureFlags(flags = it) }
                ConfigType.SERVER_CONFIG -> items.toConfig<ServerConfigs>()?.let { configUseCases.updateServerConfigs(configs = it) }
            }

            val persisted = items.associate { it.uuid to it.value }
            updateState { current ->
                val currentItems = current.editableItems(configType = action.configType) ?: return@updateState current
                current.withItems(
                    configType = action.configType,
                    items = currentItems.map { if (it.pending && persisted[it.uuid] == it.value) it.copy(pending = false) else it }.toPersistentList()
                )
            }

            Telemetry.info(tag = TAG, message = "Persisted the ${action.configType} section")
        }
    }

    /** Whether the value of this entry can be saved: any toggle, a minimum app version no newer than this app, an update link the server accepts, or a number for every other form. */
    private val ConfigItem.persistable: Boolean
        get() = when (val value = value) {
            is ConfigValue.Toggle -> true
            is ConfigValue.Form -> when (name) {
                ServerConfigs::minClientVersion.name -> value.value.toLongOrNull()?.let { it <= App.versionNumber } ?: false
                ServerConfigs::updateLinkAndroid.name,
                ServerConfigs::updateLinkIos.name,
                ServerConfigs::updateLinkMac.name,
                ServerConfigs::updateLinkWindows.name,
                ServerConfigs::updateLinkLinux.name -> value.value.isEmpty() || value.value.isHttpsUri()

                else -> value.value.toDoubleOrNull() != null
            }
        }

    /**
     * Gets the entries of the editable section of [configType].
     *
     * @param configType The config type whose section is read.
     * @return The entries of that section, or `null` when it is missing or not editable.
     */
    private fun ConfigsScreenState.editableItems(configType: ConfigType): ImmutableList<ConfigItem>? =
        sections.firstOrNull { it.configType == configType && it.editable }?.items

    /**
     * Replaces the entries of the [configType] section, leaving every other section untouched.
     *
     * @param configType The config type whose section is being replaced.
     * @param items The new entries of that section.
     * @return The updated state.
     */
    private fun ConfigsScreenState.withItems(configType: ConfigType, items: ImmutableList<ConfigItem>): ConfigsScreenState =
        copy(sections = sections.map { if (it.configType == configType) it.copy(items = items) else it }.toPersistentList())

    /**
     * Sets the values of the [configType] section to those of [items], matched by name. Entries with a pending edit keep their value.
     *
     * @param configType The config type whose section is being refreshed.
     * @param items The entries holding the new values.
     * @return The updated state.
     */
    private fun ConfigsScreenState.refreshItems(configType: ConfigType, items: List<ConfigItem>): ConfigsScreenState {
        val values = items.associate { it.name to it.value }
        return copy(sections = sections.map { section ->
            if (section.configType != configType) section else section.copy(
                items = section.items.map { item ->
                    val value = values[item.name]
                    if (item.pending || value == null) item else item.copy(value = value)
                }.toPersistentList()
            )
        }.toPersistentList())
    }

    /**
     * Converts this serializable value into one [ConfigItem] per field, using [map] to look up each field's description and [toValue] to build its value.
     *
     * @param configType The config type the entries belong to, giving their translation keys.
     * @param map Map of field name to its display description.
     * @param toValue Converts a field's JSON value into a [ConfigValue].
     * @return The list of config items, or an empty list if this value could not be encoded.
     */
    private inline fun <reified T> T.toConfigItems(
        configType: ConfigType,
        map: Map<String, String>,
        toValue: (JsonPrimitive) -> ConfigValue
    ): ImmutableList<ConfigItem> = encodeToJson(value = this)?.jsonObject?.map { [name, value] ->
        ConfigItem(
            name = name,
            description = map[name].orEmpty(),
            translationKey = configType.translationKey(name = name),
            value = toValue(value.jsonPrimitive)
        )
    }.orEmpty().toPersistentList()

    /**
     * Converts this list of config items back into an instance of [T] by encoding each item's value as a JSON field keyed by its name.
     *
     * @return The decoded config, or `null` if decoding failed.
     */
    private inline fun <reified T> List<ConfigItem>.toConfig(): T? =
        decodeFromJson<T>(value = JsonObject(content = associate { config ->
            config.name to config.value.let {
                when (it) {
                    is ConfigValue.Toggle -> JsonPrimitive(value = it.value)
                    is ConfigValue.Form -> JsonPrimitive(value = it.value)
                }
            }
        }))

    /**
     * Requests a sync of the client and server flags and configs, while the [ClientFlags.syncOnShow] flag is on.
     *
     * @return The [Job] representing this execution, or `null` when the flag is off.
     */
    private fun sync(): Job? {
        if (!ClientFlags.value.syncOnShow) return null
        return launch(id = "sync") {
            configUseCases.syncFeatureFlags()
            configUseCases.syncConfigs()
            configUseCases.syncServerFeatureFlags()
            configUseCases.syncServerConfigs()
        }
    }

    companion object {
        private const val TAG = "ConfigsScreenStore"
    }
}
