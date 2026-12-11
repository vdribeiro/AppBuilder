package com.app.builder.data.storage

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.hardware.Hardware
import com.app.builder.data.theme.CustomTheme
import com.app.builder.domain.EntityType

/** The index of every file in this module. */
object AppFile {

    /** Theme preferences. */
    data object Theme: StorageFile<CustomTheme>(path = "theme", encrypted = false) {
        override val serializer: KSerializer<CustomTheme> = CustomTheme.serializer()
    }

    /** The best score of each mini-game on this device, by the game's name. */
    data object GameScores: StorageFile<Map<String, Int>>(path = "game_scores") {
        override val serializer: KSerializer<Map<String, Int>> = MapSerializer(keySerializer = String.serializer(), valueSerializer = Int.serializer())
    }

    /** The names of the mini-games whose sound is muted on this device. */
    data object GameMutes: StorageFile<Set<String>>(path = "game_mutes") {
        override val serializer: KSerializer<Set<String>> = SetSerializer(elementSerializer = String.serializer())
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
            /** The delta sync watermark of every user: the latest server receipt time received, less the sync overlap. */
            USERS_LAST_SYNC_UTC,
            /** The delta sync watermark of one user alone: the latest server receipt time received, less the sync overlap. */
            OWN_USERS_LAST_SYNC_UTC,
            /** The delta sync watermark of the accounts of every user: the latest server receipt time received, less the sync overlap. */
            ACCOUNTS_LAST_SYNC_UTC,
            /** The delta sync watermark of the account of one user alone: the latest server receipt time received, less the sync overlap. */
            OWN_ACCOUNTS_LAST_SYNC_UTC,
            /** The delta sync watermark of the time punches of every user: the latest server receipt time received, less the sync overlap. */
            TIME_PUNCHES_LAST_SYNC_UTC,
            /** The delta sync watermark of the time punches of one user alone: the latest server receipt time received, less the sync overlap. */
            OWN_TIME_PUNCHES_LAST_SYNC_UTC,
            /** The delta sync watermark of the device locations of every user: the latest server receipt time received, less the sync overlap. */
            DEVICE_LOCATIONS_LAST_SYNC_UTC,
            /** The delta sync watermark of the device locations of one user alone: the latest server receipt time received, less the sync overlap. */
            OWN_DEVICE_LOCATIONS_LAST_SYNC_UTC,
            /** The delta sync watermark of tasks: the latest server receipt time received, less the sync overlap. */
            TASKS_LAST_SYNC_UTC,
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

    /** The hardware each user switched off on this device, kept for every user in one file and read and written for the current user, or under an empty key for the guest. */
    data object HardwarePreferences: StorageFile<Map<String, Set<Hardware>>>(path = "hardware_preferences") {
        override val serializer: KSerializer<Map<String, Set<Hardware>>> =
            MapSerializer(keySerializer = String.serializer(), valueSerializer = SetSerializer(elementSerializer = Hardware.serializer()))

        /**
         * Switches a hardware on or off for the current user and saves the choice.
         *
         * @param hardware The hardware to switch.
         * @param enabled `true` to switch it on, `false` to switch it off.
         * @return `true` if the file was saved, `false` otherwise.
         */
        suspend fun set(hardware: Hardware, enabled: Boolean): Boolean {
            val key = Preferences.cache().value.currentUserKey()
            return save { preferences ->
                val disabled = preferences?.get(key = key).orEmpty()
                preferences.orEmpty() + (key to if (enabled) disabled - hardware else disabled + hardware)
            }
        }

        /**
         * Follows the hardware the current user switched off, switching when the current user changes.
         *
         * @return A flow of the hardware switched off, empty while none is.
         */
        suspend fun disabled(): Flow<Set<Hardware>> = combine(flow = Preferences.cache(), flow2 = cache()) { preferences, files ->
            files?.get(key = preferences.currentUserKey()).orEmpty()
        }
    }

    /** The entity types whose notifications each user hid on this device, kept for every user in one file and read and written for the current user, or under an empty key for the guest. */
    data object NotificationPreferences: StorageFile<Map<String, Set<EntityType>>>(path = "notification_preferences") {
        override val serializer: KSerializer<Map<String, Set<EntityType>>> =
            MapSerializer(keySerializer = String.serializer(), valueSerializer = SetSerializer(elementSerializer = EntityType.serializer()))

        /**
         * Shows or hides the notifications of an entity type for the current user and saves the choice.
         *
         * @param entityType The entity type to show or hide.
         * @param shown `true` to show its notifications, `false` to hide them.
         * @return `true` if the file was saved, `false` otherwise.
         */
        suspend fun set(entityType: EntityType, shown: Boolean): Boolean {
            val key = Preferences.cache().value.currentUserKey()
            return save { preferences ->
                val hidden = preferences?.get(key = key).orEmpty()
                preferences.orEmpty() + (key to if (shown) hidden - entityType else hidden + entityType)
            }
        }

        /**
         * Follows the entity types whose notifications the current user hid, switching when the current user changes.
         *
         * @return A flow of the hidden entity types, empty while none is.
         */
        suspend fun hidden(): Flow<Set<EntityType>> = combine(flow = Preferences.cache(), flow2 = cache()) { preferences, files ->
            files?.get(key = preferences.currentUserKey()).orEmpty()
        }

        /**
         * Checks whether a user hid the notifications of an entity type.
         *
         * @param userUuid The user, or `null` for the guest.
         * @param entityType The entity type.
         * @return `true` if the user hid its notifications, `false` otherwise.
         */
        suspend fun hides(userUuid: Uuid?, entityType: EntityType): Boolean =
            entityType in cache().value?.get(key = userUuid?.toString().orEmpty()).orEmpty()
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
     * @property count Number of items the list showed last, or `null` until the list saves one.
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
        val count: Int? = null,
    )

    /**
     * The list preferences of a screen, kept for every user in one file and read and written for the current user, or under an empty key for the guest.
     *
     * @param path The filename of the file.
     */
    abstract class ActionBarFile(path: String) {

        /** The file holding the list preferences of every user, by user UUID. */
        val file: StorageFile<Map<String, ActionBarData>> = object: StorageFile<Map<String, ActionBarData>>(path = path) {
            override val serializer: KSerializer<Map<String, ActionBarData>> =
                MapSerializer(keySerializer = String.serializer(), valueSerializer = ActionBarData.serializer())
        }

        /** The filename of the file. */
        val path: String get() = file.path

        /** The cached list preferences of the current user, read without suspending: `null` until [load], [save] or [cache] has read the files. */
        val cachedValue: ActionBarData? get() = file.cacheFlow.value?.get(key = Preferences.cacheFlow.value.currentUserKey())

        /**
         * Reads the list preferences of the current user from the file.
         *
         * @return The list preferences, or `null` when none are saved.
         */
        suspend fun load(): ActionBarData? = file.load()?.get(key = Preferences.cache().value.currentUserKey())

        /**
         * Transforms the list preferences of the current user and saves them, removing them when the transformation returns `null`.
         *
         * @param function Receives the current list preferences and returns the updated ones.
         * @return `true` if the file was saved, `false` otherwise.
         */
        suspend fun save(function: (ActionBarData?) -> ActionBarData?): Boolean {
            val key = Preferences.cache().value.currentUserKey()
            return file.save { preferences ->
                val others = preferences.orEmpty() - key
                function(preferences?.get(key = key))?.let { others + (key to it) } ?: others
            }
        }

        /**
         * Saves the number of items the list shows for the current user, when it differs from the saved one.
         *
         * @param count Number of items the list shows.
         */
        suspend fun saveCount(count: Int) {
            if (cachedValue?.count != count) save { (it ?: ActionBarData()).copy(count = count) }
        }

        /**
         * Follows the list preferences of the current user, switching when the current user changes.
         *
         * @return A flow of the list preferences, `null` while none are saved.
         */
        suspend fun cache(): Flow<ActionBarData?> = combine(flow = Preferences.cache(), flow2 = file.cache()) { preferences, files ->
            files?.get(key = preferences.currentUserKey())
        }
    }

    /** Translation preferences. */
    data object TranslationPreferences: ActionBarFile(path = "translation_preferences")

    /** Registry preferences. */
    data object RegistryPreferences: ActionBarFile(path = "registry_preferences")

    /** User preferences. */
    data object UserPreferences: ActionBarFile(path = "user_preferences")

    /** Time punch preferences. */
    data object TimePunchPreferences: ActionBarFile(path = "time_punch_preferences")

    /** Device location preferences. */
    data object DeviceLocationPreferences: ActionBarFile(path = "device_location_preferences")

    /** Task preferences. */
    data object TaskPreferences: ActionBarFile(path = "task_preferences")

    /** Building preferences. */
    data object BuildingPreferences: ActionBarFile(path = "building_preferences")

    /** Equipment preferences. */
    data object EquipmentPreferences: ActionBarFile(path = "equipment_preferences")

    /** Material preferences. */
    data object MaterialPreferences: ActionBarFile(path = "material_preferences")

    /** Every screen preferences files in this module. */
    val preferences: List<ActionBarFile> = listOf(
        TranslationPreferences,
        RegistryPreferences,
        UserPreferences,
        TimePunchPreferences,
        DeviceLocationPreferences,
        TaskPreferences,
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
        HardwarePreferences,
        NotificationPreferences,
        GameScores,
        GameMutes,
    ) + preferences.map { it.file }
}

/**
 * Gets the key of the current user in a file kept for every user.
 *
 * @return The UUID of the current user, or an empty key for the guest.
 */
private fun Map<AppFile.Preferences.Key, String>?.currentUserKey(): String = this?.get(key = AppFile.Preferences.Key.CURRENT_USER).orEmpty()
