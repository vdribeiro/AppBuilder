package com.app.builder.ui.navigation.translations

import kotlin.test.Test
import kotlinx.coroutines.flow.flowOf
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.translation.toTranslationSchema
import com.app.builder.domain.translation.Translation
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore

class TranslationsScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** Every [Translation.Property] name, so every property is searchable and visible. */
    private val properties = Translation.Property.entries.map { it.name }

    /** Seeds translations in English and Portuguese and the current user's translation preferences. */
    private suspend fun seed() {
        val translationDao = dependency.get()
            .database
            .translationQueries
        listOf(
            Translation(languageIso = "en", key = "yes", value = "Yes"),
            Translation(languageIso = "en", key = "no", value = "No"),
            Translation(languageIso = "pt", key = "yes", value = "Sim"),
        ).forEach { translationDao.upsertTranslation(Translation = it.toTranslationSchema()) }
        AppFile.translationPreferences.save { ActionBarFile.Data(searchableProperties = properties, visibleProperties = properties, sortProperty = Translation.Property.KEY.name, sortAscending = true) }
    }

    /**
     * Creates the translations store on [useCases], listing the device language English.
     *
     * @param useCases The use cases of the current user.
     * @return The [TranslationsScreenStore].
     */
    private fun translationsStore(useCases: UseCases): TranslationsScreenStore = store {
        TranslationsScreenStore(
            state = TranslationsScreenState(),
            translationUseCases = useCases.translationUseCases,
            authenticationUseCases = useCases.authenticationUseCases,
            languageFlow = flowOf(value = "en")
        )
    }

    /**
     * Creates the filters store on the translation preferences.
     *
     * @return The [FiltersStore].
     */
    private fun filtersStore(): FiltersStore = store { FiltersStore(state = FiltersState(), actionBarFile = AppFile.translationPreferences) }

    /** Verifies that the screen shows a tab per language over the translations of the selected one, and that selecting a tab lists its language. */
    @Test
    fun languageTabsSwitchTheList() = runUITest {
        seed()
        val useCases = dependency.get().userGraph.useCases
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val store = translationsStore(useCases = useCases)

        setUI { TranslationsScreen(sessionStore = sessionStore, filtersStore = filtersStore(), store = store) }

        waitUntil { store.state.translations.size == 2 }
        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "translation_languages").assertIsDisplayed()
        onNodeWithText(text = "translation_language_en").assertIsSelected()
        onNodeWithTag(testTag = "translation_list").assertIsDisplayed()
        onNodeWithText(text = "No").assertIsDisplayed()
        onNodeWithText(text = "Yes").assertIsDisplayed()

        onNodeWithText(text = "translation_language_pt").performClick()

        waitUntil { store.state.selectedLanguage == "pt" && store.state.translations.size == 1 }
        onNodeWithText(text = "translation_language_pt").assertIsSelected()
        onNodeWithText(text = "Sim").assertIsDisplayed()
        onNodeWithText(text = "No").assertDoesNotExist()
    }

    /** Verifies that a guest sees the translations but cannot edit them. */
    @Test
    fun guestCannotEdit() = runUITest {
        seed()
        val useCases = dependency.get().userGraph.useCases
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val store = translationsStore(useCases = useCases)

        setUI { TranslationsScreen(sessionStore = sessionStore, filtersStore = filtersStore(), store = store) }

        waitUntil { store.state.translations.size == 2 }
        onNodeWithTag(testTag = "translation_value_0").assertDoesNotExist()
        onNodeWithTag(testTag = "translation_row_0").assertIsDisplayed()
    }

    /** Verifies that a user with write permission edits a value in the list and the store keeps it. */
    @Test
    fun editValue() = runUITest { dispatcher ->
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        seed()
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val store = translationsStore(useCases = useCases)

        setUI { TranslationsScreen(sessionStore = sessionStore, filtersStore = filtersStore(), store = store) }

        waitUntil { store.state.editable && store.state.translations.size == 2 }
        val index = store.state.translations.indexOfFirst { it.translation.key == "yes" }
        waitUntil { onAllNodesWithTag(testTag = "translation_value_$index").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag(testTag = "translation_value_$index").assertIsDisplayed().performTextReplacement(text = "Yep")

        waitUntil { store.state.translations.any { it.translation.key == "yes" && it.translation.value == "Yep" } }
        dispatcher.scheduler.advanceTimeBy(delayTimeMillis = ClientConfigs.value.inputDebounceMillis)
        dispatcher.scheduler.runCurrent()
        waitUntil { store.state.translations.none { it.pending } }
    }
}
