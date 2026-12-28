package com.app.builder.data.storage.file

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.data.storage.CurrentUserKey
import com.app.builder.data.storage.StorageFile

/**
 * The list preferences of a screen, kept for every user in one file and read and written for the current user, or under an empty key for the guest.
 *
 * @param path The filename of the file.
 * @property currentUserKey Supplies the key of the current user.
 */
class ActionBarFile(
    path: String,
    private val currentUserKey: CurrentUserKey
) {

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
     * @property showMine Whether the list shows only the items of the current user.
     * @property showDeleted Whether deleted items are shown in the list.
     * @property count Number of items the list showed last, or `null` until the list saves one.
     */
    @Serializable
    data class Data(
        val filtersExpanded: Boolean = false,
        val searchExpanded: Boolean = false,
        val search: String = "",
        val searchableProperties: List<String> = emptyList(),
        val sortAscending: Boolean = false,
        val sortProperty: String = "",
        val visibleProperties: List<String> = emptyList(),
        val showMine: Boolean = false,
        val showDeleted: Boolean = false,
        val count: Int? = null,
    )

    /** The file holding the list preferences of every user, by user UUID. */
    val file: StorageFile<Map<String, Data>> = object: StorageFile<Map<String, Data>>(path = path) {
        override val serializer: KSerializer<Map<String, Data>> =
            MapSerializer(keySerializer = String.serializer(), valueSerializer = Data.serializer())
    }

    /** The filename of the file. */
    val path: String get() = file.path

    /** The cached list preferences of the current user, read without suspending: `null` until [load], [save] or [cache] has read the files. */
    val cachedValue: Data? get() = file.cacheFlow.value?.get(key = currentUserKey.cachedKey)

    /**
     * Reads the list preferences of the current user from the file.
     *
     * @return The list preferences, or `null` when none are saved.
     */
    suspend fun load(): Data? = withContext(context = Dispatcher.IO) {
        file.load()?.get(key = currentUserKey.key().first())
    }

    /**
     * Transforms the list preferences of the current user and saves them, removing them when the transformation returns `null`.
     *
     * @param function Receives the current list preferences and returns the updated ones.
     * @return `true` if the file was saved, `false` otherwise.
     */
    suspend fun save(function: (Data?) -> Data?): Boolean = withContext(context = Dispatcher.IO) {
        val key = currentUserKey.key().first()
        file.save { preferences ->
            val others = preferences.orEmpty() - key
            function(preferences?.get(key = key))?.let { others + (key to it) } ?: others
        }
    }

    /**
     * Saves the number of items the list shows for the current user, when it differs from the saved one.
     *
     * @param count Number of items the list shows.
     */
    suspend fun saveCount(count: Int) = withContext(context = Dispatcher.IO) {
        if (cachedValue?.count != count) save { (it ?: Data()).copy(count = count) }
    }

    /**
     * Follows the list preferences of the current user, switching when the current user changes.
     *
     * @return A flow of the list preferences, `null` while none are saved.
     */
    suspend fun cache(): Flow<Data?> = withContext(context = Dispatcher.IO) {
        combine(flow = currentUserKey.key(), flow2 = file.cache()) { key, files ->
            files?.get(key = key)
        }
    }
}
