package com.app.builder.ui.navigation.translations

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import com.app.builder.domain.translation.Translation
import com.app.builder.ui.feature.translation.TranslationItem

/** Actions that can be dispatched to a translations store. */
sealed interface TranslationsScreenAction {
    /**
     * Selects the language whose translations are listed.
     *
     * @param languageIso ISO code of the selected language.
     */
    data class SelectLanguage(val languageIso: String): TranslationsScreenAction

    /**
     * Changes the value of a listed translation.
     *
     * @param key Key of the translation.
     * @param value The new value.
     */
    data class UpdateValue(val key: String, val value: String): TranslationsScreenAction

    /** Requests a translations sync. */
    data object SyncTranslations: TranslationsScreenAction
}

/**
 * State of the translations screen, holding the available languages and the translations of the selected one.
 *
 * @property languages ISO codes of the languages holding translations, in tab order.
 * @property selectedLanguage ISO code of the language whose translations are listed, or `null` while there are no languages.
 * @property translations Translations of [selectedLanguage] currently displayed.
 * @property visibleProperties Translation properties shown on each row.
 * @property editable Whether the current user has write permission on translations.
 */
data class TranslationsScreenState(
    val languages: ImmutableList<String> = persistentListOf(),
    val selectedLanguage: String? = null,
    val translations: ImmutableList<TranslationItem> = persistentListOf(),
    val visibleProperties: ImmutableSet<Translation.Property> = persistentSetOf(),
    val editable: Boolean = false,
)
