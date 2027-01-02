package com.app.builder.ui.navigation.translations

import kotlinx.collections.immutable.toPersistentList
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.mapNotNull
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.locale.DEFAULT_LANGUAGE
import com.app.builder.core.locale.now
import com.app.builder.core.locale.observeLanguage
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.translation.TranslationUseCases
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.translation.Translation
import com.app.builder.ui.feature.translation.TranslationItem
import com.app.builder.ui.feature.translation.filtered
import com.app.builder.ui.feature.translation.toTranslationProperties
import com.app.builder.ui.store.Store

/**
 * Store backing the translations screen, listing the available languages, combining the translations of the selected one with the shared action bar state to filter and sort them, and saving the edits to their values.
 *
 * @param state Initial translations state.
 * @property translationUseCases Use cases used to observe languages and translations, to update a translation and to sync them.
 * @property authenticationUseCases Use cases used to observe the current user's permissions.
 * @property languageFlow Emits the ISO 639-1 code of the app language, selected first when it holds translations.
 */
class TranslationsScreenStore(
    state: TranslationsScreenState,
    private val translationUseCases: TranslationUseCases,
    private val authenticationUseCases: AuthenticationUseCases,
    private val languageFlow: Flow<String> = observeLanguage()
): Store<TranslationsScreenState, TranslationsScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: TranslationsScreenState, action: TranslationsScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is TranslationsScreenAction.SelectLanguage -> selectLanguage(action = action)
            is TranslationsScreenAction.UpdateValue -> updateValue(state = state, action = action)
            TranslationsScreenAction.SyncTranslations -> syncTranslations()
        }
    }

    /**
     * Observes the current user's write permission on translations, the languages, keeping a language selected, and the translations of the selected language.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        authenticationUseCases.observeCurrentAccount().observe(id = "current_account") { account ->
            val editable = account?.hasPermission(permissionType = PermissionType.TRANSLATION, action = PermissionAction.EDIT) == true
            updateState { it.copy(editable = editable) }
        }

        combine(
            flow = translationUseCases.observeLanguages(),
            flow2 = languageFlow
        ) { languages, locale ->
            languages to locale
        }.observe(id = "languages") { [languages, locale] ->
            updateState { state ->
                val selectedLanguage = state.selectedLanguage?.takeIf { it in languages }
                    ?: locale.takeIf { it in languages }
                    ?: DEFAULT_LANGUAGE.takeIf { it in languages }
                    ?: languages.firstOrNull()
                state.copy(languages = languages.toPersistentList(), selectedLanguage = selectedLanguage)
            }
        }

        val translationsFlow = stateFlow
            .map { it.selectedLanguage }
            .distinctUntilChanged()
            .flatMapLatest { languageIso ->
                languageIso?.let { translationUseCases.observeTranslations(languageIso = it) } ?: flowOf(value = emptyList())
            }
        val actionBarDataFlow = AppFile.translationPreferences.cache()
            .mapNotNull { it }
            .distinctUntilChanged()

        combine(
            flow = translationsFlow,
            flow2 = actionBarDataFlow,
        ) { translations, actionBarData ->
            translations.filtered(actionBarData = actionBarData).map { TranslationItem(translation = it) }.toPersistentList() to actionBarData.visibleProperties.toTranslationProperties()
        }
            .flowOn(context = Dispatcher.Default)
            .observe(id = "filterTranslations") { [translations, visibleProperties] ->
                updateState { state ->
                    val pending = state.translations.filter { it.pending }.associateBy { it.translation.key }
                    state.copy(translations = translations.map { pending[it.translation.key] ?: it }.toPersistentList(), visibleProperties = visibleProperties)
                }
                AppFile.translationPreferences.saveCount(count = translations.size)
            }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Selects the language whose translations are listed and clears the pending mark of the listed ones.
     *
     * @param action Action carrying the ISO code of the selected language.
     * @return The [Job] representing this execution.
     */
    private fun selectLanguage(action: TranslationsScreenAction.SelectLanguage): Job = launch(id = "selectLanguage") {
        updateState { state ->
            state.copy(
                selectedLanguage = action.languageIso,
                translations = state.translations.map { it.copy(pending = false) }.toPersistentList()
            )
        }
    }

    /**
     * Shows the new value on its listed translation as pending and, once no further change to it arrives, updates the translation in the language selected when the action was sent.
     * Does nothing when the current user can't edit translations.
     *
     * @param state State holding the selected language and whether translations are editable.
     * @param action Action carrying the key of the translation and its new value.
     * @return The [Job] representing this execution, or `null` when nothing is updated.
     */
    private fun updateValue(state: TranslationsScreenState, action: TranslationsScreenAction.UpdateValue): Job? {
        val languageIso = state.selectedLanguage
        if (!state.editable || languageIso == null) return null

        updateState { current ->
            current.copy(translations = current.translations.map { if (it.translation.key == action.key) it.copy(translation = it.translation.copy(value = action.value), pending = true) else it }.toPersistentList())
        }

        return launch(id = "update-$languageIso-${action.key}") {
            delay(timeMillis = ClientConfigs.value.inputDebounceMillis)

            translationUseCases.updateTranslation(translation = action.toTranslation(languageIso = languageIso))
            updateState { current ->
                current.copy(translations = current.translations.map { if (it.translation.key == action.key) it.copy(pending = false) else it }.toPersistentList())
            }
            Telemetry.info(tag = TAG, message = "Updated translation $languageIso/${action.key}")
        }
    }

    /**
     * Requests a translations sync, while the [ClientFlags.syncOnShow] flag is on.
     *
     * @return The [Job] representing this execution, or `null` when the flag is off.
     */
    private fun syncTranslations(): Job? {
        if (!ClientFlags.value.syncOnShow) return null
        return launch(id = "syncTranslations") {
            translationUseCases.syncTranslations()
        }
    }

    /**
     * Maps a changed value to the [Translation] that saves it, modified now.
     *
     * @param languageIso The language of the translation.
     * @return The corresponding [Translation] instance.
     */
    private fun TranslationsScreenAction.UpdateValue.toTranslation(languageIso: String): Translation = Translation(
        languageIso = languageIso,
        key = key,
        modifiedAt = now(),
        value = value
    )

    companion object {
        private const val TAG = "TranslationsScreenStore"
    }
}
