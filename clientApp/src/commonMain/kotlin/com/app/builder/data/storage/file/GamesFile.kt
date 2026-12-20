package com.app.builder.data.storage.file

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import com.app.builder.data.storage.StorageFile

/** The mini-game data on this device. */
class GamesFile: StorageFile<GamesFile.Data>(path = "games") {

    /**
     * The mini-game data on this device.
     *
     * @property scores The best score of each mini-game, by the game's name.
     * @property mutes The names of the mini-games whose sound is muted.
     */
    @Serializable
    data class Data(
        val scores: Map<String, Int> = emptyMap(),
        val mutes: Set<String> = emptySet(),
    )

    override val serializer: KSerializer<Data> = Data.serializer()
}
