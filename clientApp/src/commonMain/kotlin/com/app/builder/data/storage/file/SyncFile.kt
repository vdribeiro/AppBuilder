package com.app.builder.data.storage.file

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.data.storage.StorageFile

/** Watermarks recording when each entity type was last synchronized with the server, by [name]. */
class SyncFile: StorageFile<Map<String, String>>(path = "sync") {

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
        /** The delta sync watermark of registered codes: the latest server receipt time received, less the sync overlap. */
        REGISTERED_CODES_LAST_SYNC_UTC,
        /** The delta sync watermark of tasks: the latest server receipt time received, less the sync overlap. */
        TASKS_LAST_SYNC_UTC,
        /** The delta sync watermark of the tasks assigned to one user alone: the latest server receipt time received, less the sync overlap. */
        OWN_TASKS_LAST_SYNC_UTC,
        /** The delta sync watermark of files: the latest server receipt time received, less the sync overlap. */
        FILES_LAST_SYNC_UTC,
        /** The delta sync watermark of the files owned by one user and the public ones alone: the latest server receipt time received, less the sync overlap. */
        OWN_FILES_LAST_SYNC_UTC,
        /** The delta sync watermark of buildings: the latest server receipt time received, less the sync overlap. */
        BUILDINGS_LAST_SYNC_UTC,
        /** The delta sync watermark of the buildings of one user alone: the latest server receipt time received, less the sync overlap. */
        OWN_BUILDINGS_LAST_SYNC_UTC,
        /** The delta sync watermark of equipments: the latest server receipt time received, less the sync overlap. */
        EQUIPMENTS_LAST_SYNC_UTC,
        /** The delta sync watermark of the equipments of one user alone: the latest server receipt time received, less the sync overlap. */
        OWN_EQUIPMENTS_LAST_SYNC_UTC,
        /** The delta sync watermark of building equipments: the latest server receipt time received, less the sync overlap. */
        BUILDING_EQUIPMENTS_LAST_SYNC_UTC,
        /** The delta sync watermark of the building equipments of one user alone: the latest server receipt time received, less the sync overlap. */
        OWN_BUILDING_EQUIPMENTS_LAST_SYNC_UTC,
        /** The delta sync watermark of materials: the latest server receipt time received, less the sync overlap. */
        MATERIALS_LAST_SYNC_UTC,
        /** The delta sync watermark of roles: the latest server receipt time received, less the sync overlap. */
        ROLES_LAST_SYNC_UTC,
        /** The delta sync watermark of building materials: the latest server receipt time received, less the sync overlap. */
        BUILDING_MATERIALS_LAST_SYNC_UTC,
        /** The delta sync watermark of the building materials of one user alone: the latest server receipt time received, less the sync overlap. */
        OWN_BUILDING_MATERIALS_LAST_SYNC_UTC,
        /** The delta sync watermark of building users: the latest server receipt time received, less the sync overlap. */
        BUILDING_USERS_LAST_SYNC_UTC,
        /** The delta sync watermark of the building users of one user alone: the latest server receipt time received, less the sync overlap. */
        OWN_BUILDING_USERS_LAST_SYNC_UTC,
        /** The delta sync watermark of equipment users: the latest server receipt time received, less the sync overlap. */
        EQUIPMENT_USERS_LAST_SYNC_UTC,
        /** The delta sync watermark of the equipment users of one user alone: the latest server receipt time received, less the sync overlap. */
        OWN_EQUIPMENT_USERS_LAST_SYNC_UTC
    }

    override val serializer: KSerializer<Map<String, String>> =
        MapSerializer(keySerializer = String.serializer(), valueSerializer = String.serializer())

    /**
     * Finds the latest server receipt time among [latest] and the [items].
     *
     * @param latest The latest receipt time found so far, or `null` when there is none.
     * @param items The items of a delta sync page.
     * @param receivedAt Returns the server receipt time of an item, or `null` when it has none.
     * @return The latest receipt time, or `null` when there is none.
     */
    fun <T> latestReceivedAt(latest: Instant?, items: List<T>, receivedAt: (T) -> Instant?): Instant? =
        (items.mapNotNull(transform = receivedAt) + listOfNotNull(latest)).maxOrNull()

    /**
     * Gets the watermark under [key].
     *
     * @param key The key of the watermark.
     * @param userUuid The user whose rows the watermark covers, or `null` when it covers the rows of every user.
     * @return The watermark, or `null` when none is saved.
     */
    suspend fun watermark(key: Key, userUuid: Uuid? = null): String? = withContext(context = Dispatcher.IO) {
        cache().value.orEmpty()[name(key = key, userUuid = userUuid)]
    }

    /**
     * Saves the delta sync watermark under [key]: [latestReceivedAt] less [ClientConfigs.syncOverlapMillis]. Nothing is saved when [latestReceivedAt] is `null`.
     *
     * @param key The key of the watermark.
     * @param userUuid The user whose rows the watermark covers, or `null` when it covers the rows of every user.
     * @param latestReceivedAt The latest server receipt time the sync received, or `null` when it received nothing.
     */
    suspend fun saveWatermark(key: Key, userUuid: Uuid? = null, latestReceivedAt: Instant?) = withContext(context = Dispatcher.IO) {
        val latest = latestReceivedAt ?: return@withContext
        val watermark = latest - ClientConfigs.value.syncOverlapMillis.milliseconds
        save { it.orEmpty().plus(pair = (name(key = key, userUuid = userUuid) to watermark.toString())) }
    }

    /**
     * Gets the name the watermark under [key] is stored by.
     *
     * @param key The key of the watermark.
     * @param userUuid The user whose rows the watermark covers, or `null` when it covers the rows of every user.
     * @return The name of [key], followed by [userUuid] when given.
     */
    private fun name(key: Key, userUuid: Uuid? = null): String =
        if (userUuid == null) key.name else "${key.name}:$userUuid"
}
