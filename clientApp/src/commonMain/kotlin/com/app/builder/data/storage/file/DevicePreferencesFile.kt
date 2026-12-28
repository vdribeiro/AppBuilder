package com.app.builder.data.storage.file

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.data.storage.CurrentUserKey
import com.app.builder.data.storage.StorageFile

/**
 * The preferences each user set on this device, kept for every user in one file and read and written for the current user, or under an empty key for the guest.
 * A user whose preferences are all at their defaults has no entry.
 *
 * @property currentUserKey Supplies the key of the current user.
 */
class DevicePreferencesFile(
    private val currentUserKey: CurrentUserKey
): StorageFile<Map<String, DevicePreferencesFile.Data>>(path = "device_preferences") {

    /**
     * The preferences of one user on this device.
     *
     * @property nfc Whether the user left NFC on.
     * @property location Whether the user left the device location on.
     * @property navigationOrder The order the user put the navigation routes in, as route names, empty for the default order.
     */
    @Serializable
    data class Data(
        val nfc: Boolean = true,
        val location: Boolean = true,
        val navigationOrder: List<String> = emptyList(),
    )

    override val serializer: KSerializer<Map<String, Data>> =
        MapSerializer(keySerializer = String.serializer(), valueSerializer = Data.serializer())

    /**
     * Switches NFC on or off for the current user and saves the choice.
     *
     * @param enabled `true` to switch it on, `false` to switch it off.
     * @return `true` if the file was saved, `false` otherwise.
     */
    suspend fun setNfc(enabled: Boolean): Boolean = withContext(context = Dispatcher.IO) {
        update { it.copy(nfc = enabled) }
    }

    /**
     * Follows whether the current user left NFC on, switching when the current user changes.
     *
     * @return A flow of whether NFC is on, `true` while nothing is saved.
     */
    suspend fun nfc(): Flow<Boolean> = withContext(context = Dispatcher.IO) {
        current().map { it.nfc }.distinctUntilChanged()
    }

    /**
     * Switches the device location on or off for the current user and saves the choice.
     *
     * @param enabled `true` to switch it on, `false` to switch it off.
     * @return `true` if the file was saved, `false` otherwise.
     */
    suspend fun setLocation(enabled: Boolean): Boolean = withContext(context = Dispatcher.IO) {
        update { it.copy(location = enabled) }
    }

    /**
     * Follows whether the current user left the device location on, switching when the current user changes.
     *
     * @return A flow of whether the device location is on, `true` while nothing is saved.
     */
    suspend fun location(): Flow<Boolean> = withContext(context = Dispatcher.IO) {
        current().map { it.location }.distinctUntilChanged()
    }

    /**
     * Saves the route order of the current user, an empty [order] restoring the default order.
     *
     * @param order The route names, in display order.
     * @return `true` if the file was saved, `false` otherwise.
     */
    suspend fun setNavigationOrder(order: List<String>): Boolean = withContext(context = Dispatcher.IO) {
        update { it.copy(navigationOrder = order) }
    }

    /**
     * Follows the route order of the current user, switching when the current user changes.
     *
     * @return A flow of the route names, in display order, empty while none is saved.
     */
    suspend fun navigationOrder(): Flow<List<String>> = withContext(context = Dispatcher.IO) {
        current().map { it.navigationOrder }.distinctUntilChanged()
    }

    /**
     * Saves the preferences of the current user after applying [function], removing the user's entry when they are all at their defaults.
     *
     * @param function Gives the new preferences from the saved ones.
     * @return `true` if the file was saved, `false` otherwise.
     */
    private suspend fun update(function: (Data) -> Data): Boolean {
        val key = currentUserKey.key().first()
        return save { preferences ->
            val others = preferences.orEmpty() - key
            val data = function(preferences?.get(key = key) ?: Data())
            if (data == Data()) others else others + (key to data)
        }
    }

    /**
     * Follows the preferences of the current user, switching when the current user changes.
     *
     * @return A flow of the preferences, at their defaults while none are saved.
     */
    private suspend fun current(): Flow<Data> = combine(flow = currentUserKey.key(), flow2 = cache()) { key, preferences ->
        preferences?.get(key = key) ?: Data()
    }
}
