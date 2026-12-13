package com.app.builder.data.storage.file

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.core.hardware.Hardware
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.StorageFile

/** The hardware each user switched off on this device, kept for every user in one file and read and written for the current user, or under an empty key for the guest. */
class HardwarePreferencesFile: StorageFile<Map<String, Set<Hardware>>>(path = "hardware_preferences") {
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
        val key = AppFile.preferences.cache().value.currentUserKey()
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
    suspend fun disabled(): Flow<Set<Hardware>> = combine(flow = AppFile.preferences.cache(), flow2 = cache()) { preferences, files ->
        files?.get(key = preferences.currentUserKey()).orEmpty()
    }
}
