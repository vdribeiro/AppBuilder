package com.app.builder.data.storage.file

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.data.storage.CurrentUserKey
import com.app.builder.data.storage.StorageFile

/**
 * The order each user put the navigation routes in on this device, as route names, kept for every user in one file and read and written for the current user, or under an empty key for the guest.
 *
 * @property currentUserKey Supplies the key of the current user.
 */
class NavigationOrderFile(
    private val currentUserKey: CurrentUserKey
): StorageFile<Map<String, List<String>>>(path = "navigation_order") {
    override val serializer: KSerializer<Map<String, List<String>>> =
        MapSerializer(keySerializer = String.serializer(), valueSerializer = ListSerializer(elementSerializer = String.serializer()))

    /**
     * Saves the route order of the current user, removing it when [order] is empty.
     *
     * @param order The route names, in display order.
     * @return `true` if the file was saved, `false` otherwise.
     */
    suspend fun set(order: List<String>): Boolean {
        val key = currentUserKey.key().first()
        return save { orders ->
            val others = orders.orEmpty() - key
            if (order.isEmpty()) others else others + (key to order)
        }
    }

    /**
     * Follows the route order of the current user, switching when the current user changes.
     *
     * @return A flow of the route names, in display order, empty while none is saved.
     */
    suspend fun order(): Flow<List<String>> = combine(flow = currentUserKey.key(), flow2 = cache()) { key, files ->
        files?.get(key = key).orEmpty()
    }
}
