package com.app.builder.domain.gateway.file

import kotlin.uuid.Uuid
import com.app.builder.core.config.ServerConfigs

/** The outcome of [FileUseCases.addFile]. */
sealed interface AddFileResult {
    /**
     * The file is saved on the device and queued to be uploaded.
     *
     * @property uuid The unique identifier of the new file.
     */
    data class Added(val uuid: Uuid): AddFileResult
    /** The content is larger than [ServerConfigs.maxFileSize]. */
    data object TooLarge: AddFileResult
    /** The account cannot create files, or the content could not be saved on the device. */
    data object Failed: AddFileResult
}
