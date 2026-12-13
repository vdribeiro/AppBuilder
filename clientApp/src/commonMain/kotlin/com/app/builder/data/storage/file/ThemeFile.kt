package com.app.builder.data.storage.file

import kotlinx.serialization.KSerializer
import com.app.builder.data.storage.StorageFile
import com.app.builder.data.theme.CustomTheme

/** Theme preferences. */
class ThemeFile: StorageFile<CustomTheme>(path = "theme", encrypted = false) {
    override val serializer: KSerializer<CustomTheme> = CustomTheme.serializer()
}
