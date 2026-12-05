package com.app.builder.data.storage

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.data.theme.CustomTheme

/** The index of every file in this module. */
object AppFile {

    /** Theme preferences. */
    data object Theme: StorageFile<CustomTheme>(path = "theme", encrypted = false) {
        override val serializer: KSerializer<CustomTheme> = CustomTheme.serializer()
    }

    /** User scoped preferences. */
    data object Preferences: StorageFile<Map<Preferences.Key, String>>(path = "preferences") {

        @Serializable
        enum class Key {
            /** The UUID of the user currently authenticated on this device. */
            CURRENT_USER
        }

        override val serializer: KSerializer<Map<Key, String>> =
            MapSerializer(keySerializer = Key.serializer(), valueSerializer = String.serializer())
    }

    /** Watermarks recording when each entity type was last synchronized with the server, by [Sync.name]. */
    data object Sync: StorageFile<Map<String, String>>(path = "sync") {

        @Serializable
        enum class Key {
            /** The delta sync watermark of the registries of every user: the latest server receipt time received, less the sync overlap. */
            REGISTRIES_LAST_SYNC_UTC,
            /** The delta sync watermark of the registries of one user alone: the latest server receipt time received, less the sync overlap. */
            OWN_REGISTRIES_LAST_SYNC_UTC,
            /** The delta sync watermark of users: the latest server receipt time received, less the sync overlap. */
            USERS_LAST_SYNC_UTC,
            /** The delta sync watermark of tasks: the latest server receipt time received, less the sync overlap. */
            TASKS_LAST_SYNC_UTC,
            /** The delta sync watermark of the time punches of every user: the latest server receipt time received, less the sync overlap. */
            TIME_PUNCHES_LAST_SYNC_UTC,
            /** The delta sync watermark of the time punches of one user alone: the latest server receipt time received, less the sync overlap. */
            OWN_TIME_PUNCHES_LAST_SYNC_UTC,
            /** The delta sync watermark of the device locations of every user: the latest server receipt time received, less the sync overlap. */
            DEVICE_LOCATIONS_LAST_SYNC_UTC,
            /** The delta sync watermark of the device locations of one user alone: the latest server receipt time received, less the sync overlap. */
            OWN_DEVICE_LOCATIONS_LAST_SYNC_UTC,
            /** The delta sync watermark of buildings: the latest server receipt time received, less the sync overlap. */
            BUILDINGS_LAST_SYNC_UTC,
            /** The delta sync watermark of equipments: the latest server receipt time received, less the sync overlap. */
            EQUIPMENTS_LAST_SYNC_UTC,
            /** The delta sync watermark of building equipments: the latest server receipt time received, less the sync overlap. */
            BUILDING_EQUIPMENTS_LAST_SYNC_UTC,
            /** The delta sync watermark of materials: the latest server receipt time received, less the sync overlap. */
            MATERIALS_LAST_SYNC_UTC,
            /** The delta sync watermark of building materials: the latest server receipt time received, less the sync overlap. */
            BUILDING_MATERIALS_LAST_SYNC_UTC,
            /** The delta sync watermark of building users: the latest server receipt time received, less the sync overlap. */
            BUILDING_USERS_LAST_SYNC_UTC,
            /** The delta sync watermark of equipment users: the latest server receipt time received, less the sync overlap. */
            EQUIPMENT_USERS_LAST_SYNC_UTC
        }

        override val serializer: KSerializer<Map<String, String>> =
            MapSerializer(keySerializer = String.serializer(), valueSerializer = String.serializer())

        /**
         * Gets the name the watermark under [key] is stored by.
         *
         * @param key The key of the watermark.
         * @param userUuid The user whose rows the watermark covers, or `null` when it covers the rows of every user.
         * @return The name of [key], followed by [userUuid] when given.
         */
        internal fun name(key: Key, userUuid: Uuid? = null): String = if (userUuid == null) key.name else "${key.name}:$userUuid"

        /**
         * Gets the watermark under [key].
         *
         * @param key The key of the watermark.
         * @param userUuid The user whose rows the watermark covers, or `null` when it covers the rows of every user.
         * @return The watermark, or `null` when none is saved.
         */
        internal suspend fun watermark(key: Key, userUuid: Uuid? = null): String? = cache().value.orEmpty()[name(key = key, userUuid = userUuid)]

        /**
         * Finds the latest server receipt time among [latest] and the [items].
         *
         * @param latest The latest receipt time found so far, or `null` when there is none.
         * @param items The items of a delta sync page.
         * @param receivedAt Returns the server receipt time of an item, or `null` when it has none.
         * @return The latest receipt time, or `null` when there is none.
         */
        internal fun <T> latestReceivedAt(latest: Instant?, items: List<T>, receivedAt: (T) -> Instant?): Instant? =
            (items.mapNotNull(transform = receivedAt) + listOfNotNull(latest)).maxOrNull()

        /**
         * Saves the delta sync watermark under [key]: [latestReceivedAt] less [ClientConfigs.syncOverlapMillis]. Nothing is saved when [latestReceivedAt] is `null`.
         *
         * @param key The key of the watermark.
         * @param userUuid The user whose rows the watermark covers, or `null` when it covers the rows of every user.
         * @param latestReceivedAt The latest server receipt time the sync received, or `null` when it received nothing.
         */
        internal suspend fun saveWatermark(key: Key, userUuid: Uuid? = null, latestReceivedAt: Instant?) {
            val latest = latestReceivedAt ?: return
            val watermark = latest - ClientConfigs.value.syncOverlapMillis.milliseconds
            save { it.orEmpty().plus(pair = (name(key = key, userUuid = userUuid) to watermark.toString())) }
        }
    }

    /** Client feature flags. */
    data object ClientFeatureFlags: StorageFile<ClientFlags>(path = "client_flags", cache = false) {
        override val serializer: KSerializer<ClientFlags> = ClientFlags.serializer()
    }

    /** Client configs. */
    data object ClientRemoteConfigs: StorageFile<ClientConfigs>(path = "client_configs", cache = false) {
        override val serializer: KSerializer<ClientConfigs> = ClientConfigs.serializer()
    }

    /** Server feature flags. */
    data object ServerFeatureFlags: StorageFile<ServerFlags>(path = "server_flags", cache = false) {
        override val serializer: KSerializer<ServerFlags> = ServerFlags.serializer()
    }

    /** Server configs. */
    data object ServerRemoteConfigs: StorageFile<ServerConfigs>(path = "server_configs", cache = false) {
        override val serializer: KSerializer<ServerConfigs> = ServerConfigs.serializer()
    }

    /**
     * Action bar data mainly used to filter, sort, and shape a list-detail view.
     *
     * @property filtersExpanded Whether the filters are expanded in the action bar.
     * @property searchExpanded Whether the search input is open in the action bar.
     * @property search Search query text.
     * @property searchableProperties Names of the property values included when searching.
     * @property sortAscending Whether the list is sorted in ascending order.
     * @property sortProperty Name of the property used to sort the list.
     * @property visibleProperties Names of the property values shown as visible columns.
     * @property showDeleted Whether deleted items are shown in the list.
     */
    @Serializable
    data class ActionBarData(
        val filtersExpanded: Boolean = false,
        val searchExpanded: Boolean = false,
        val search: String = "",
        val searchableProperties: List<String> = emptyList(),
        val sortAscending: Boolean = false,
        val sortProperty: String = "",
        val visibleProperties: List<String> = emptyList(),
        val showDeleted: Boolean = false,
    )

    /** Translation preferences. */
    data object TranslationPreferences: StorageFile<ActionBarData>(path = "translation_preferences", encrypted = false) {
        override val serializer: KSerializer<ActionBarData> = ActionBarData.serializer()
    }

    /** Registry preferences. */
    data object RegistryPreferences: StorageFile<ActionBarData>(path = "registry_preferences", encrypted = false) {
        override val serializer: KSerializer<ActionBarData> = ActionBarData.serializer()
    }

    /** User preferences. */
    data object UserPreferences: StorageFile<ActionBarData>(path = "user_preferences", encrypted = false) {
        override val serializer: KSerializer<ActionBarData> = ActionBarData.serializer()
    }

    /** Task preferences. */
    data object TaskPreferences: StorageFile<ActionBarData>(path = "task_preferences", encrypted = false) {
        override val serializer: KSerializer<ActionBarData> = ActionBarData.serializer()
    }

    /** Time punch preferences. */
    data object TimePunchPreferences: StorageFile<ActionBarData>(path = "time_punch_preferences", encrypted = false) {
        override val serializer: KSerializer<ActionBarData> = ActionBarData.serializer()
    }

    /** Device location preferences. */
    data object DeviceLocationPreferences: StorageFile<ActionBarData>(path = "device_location_preferences", encrypted = false) {
        override val serializer: KSerializer<ActionBarData> = ActionBarData.serializer()
    }

    /** Building preferences. */
    data object BuildingPreferences: StorageFile<ActionBarData>(path = "building_preferences", encrypted = false) {
        override val serializer: KSerializer<ActionBarData> = ActionBarData.serializer()
    }

    /** Equipment preferences. */
    data object EquipmentPreferences: StorageFile<ActionBarData>(path = "equipment_preferences", encrypted = false) {
        override val serializer: KSerializer<ActionBarData> = ActionBarData.serializer()
    }

    /** Material preferences. */
    data object MaterialPreferences: StorageFile<ActionBarData>(path = "material_preferences", encrypted = false) {
        override val serializer: KSerializer<ActionBarData> = ActionBarData.serializer()
    }

    /** Every screen preferences files in this module. */
    val preferences: List<StorageFile<*>> = listOf(
        TranslationPreferences,
        RegistryPreferences,
        UserPreferences,
        TaskPreferences,
        TimePunchPreferences,
        DeviceLocationPreferences,
        BuildingPreferences,
        EquipmentPreferences,
        MaterialPreferences,
    )

    /** Every file in this module. */
    val all: List<StorageFile<*>> = listOf(
        Theme,
        Preferences,
        Sync,
        ClientFeatureFlags,
        ClientRemoteConfigs,
        ServerFeatureFlags,
        ServerRemoteConfigs,
    ) + preferences
}
