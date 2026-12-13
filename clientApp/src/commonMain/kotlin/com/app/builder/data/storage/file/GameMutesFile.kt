package com.app.builder.data.storage.file

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.SetSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.data.storage.StorageFile

/** The names of the mini-games whose sound is muted on this device. */
class GameMutesFile: StorageFile<Set<String>>(path = "game_mutes") {
    override val serializer: KSerializer<Set<String>> = SetSerializer(elementSerializer = String.serializer())
}
