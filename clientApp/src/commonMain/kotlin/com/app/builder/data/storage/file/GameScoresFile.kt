package com.app.builder.data.storage.file

import kotlinx.serialization.KSerializer
import kotlinx.serialization.builtins.MapSerializer
import kotlinx.serialization.builtins.serializer
import com.app.builder.data.storage.StorageFile

/** The best score of each mini-game on this device, by the game's name. */
class GameScoresFile: StorageFile<Map<String, Int>>(path = "game_scores") {
    override val serializer: KSerializer<Map<String, Int>> = MapSerializer(keySerializer = String.serializer(), valueSerializer = Int.serializer())
}
