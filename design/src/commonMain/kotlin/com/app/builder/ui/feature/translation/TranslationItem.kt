package com.app.builder.ui.feature.translation

import androidx.compose.runtime.Immutable
import com.app.builder.domain.translation.Translation

/**
 * A translation as shown by [TranslationList].
 *
 * @property translation The translation.
 * @property pending Whether an edit to the value is currently being persisted.
 */
@Immutable
data class TranslationItem(
    val translation: Translation,
    val pending: Boolean = false,
)
