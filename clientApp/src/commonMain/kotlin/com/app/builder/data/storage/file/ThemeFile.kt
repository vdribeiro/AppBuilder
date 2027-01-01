package com.app.builder.data.storage.file

import kotlinx.serialization.KSerializer
import com.app.builder.data.storage.JsonFile
import com.app.builder.data.theme.CustomTheme

/** Theme preferences. */
class ThemeFile: JsonFile<CustomTheme>(path = "theme", encrypted = false) {
    override val serializer: KSerializer<CustomTheme> = CustomTheme.serializer()
}
