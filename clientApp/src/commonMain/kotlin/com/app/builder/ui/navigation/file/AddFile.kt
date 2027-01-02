package com.app.builder.ui.navigation.file

import com.app.builder.data.storage.PickedFile
import com.app.builder.domain.gateway.file.AddFileResult
import com.app.builder.domain.gateway.file.FileUseCases
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

/**
 * Adds a picked file and opens its detail screen.
 *
 * @param file The picked file.
 * @param fileUseCases The use cases adding the file.
 * @param router The router used for navigation.
 * @return The translation key of the message telling why the file was not added, or `null` when it was.
 */
internal suspend fun addFile(file: PickedFile, fileUseCases: FileUseCases, router: Router): String? = when (val result = fileUseCases.addFile(file = file)) {
    is AddFileResult.Added -> {
        router.navigate(screen = Screen.FileDetail(uuid = result.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
        null
    }

    AddFileResult.TooLarge -> "file_too_large"
    AddFileResult.Failed -> "file_unable_to_add"
}
