package com.app.builder.domain.gateway.translation

import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.translation.Translation

/** Defines the business workflows for browsing and editing the stored translations. */
interface TranslationUseCases {

    /** Enqueues translations synchronization. */
    suspend fun syncTranslations()

    /**
     * Observes the languages that hold at least one translation.
     *
     * @return A [Flow] emitting the ISO language codes, sorted alphabetically.
     */
    fun observeLanguages(): Flow<List<String>>

    /**
     * Observes translations matching the provided language code.
     *
     * @param languageIso The ISO language code used to filter the translations.
     * @return A [Flow] emitting the current list of translations for the specified language.
     */
    fun observeTranslations(languageIso: String): Flow<List<Translation>>

    /**
     * Updates the value and modification time of a stored translation and queues its upload.
     *
     * @param translation The translation to update, identified by its language and key.
     */
    suspend fun updateTranslation(translation: Translation)

    /**
     * Saves the language the app is shown in and sets it as the selected language.
     *
     * @param languageIso The ISO 639-1 code of the language, or `null` to follow the device language.
     */
    suspend fun selectLanguage(languageIso: String?)
}
