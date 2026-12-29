package com.app.builder.ui.navigation.configs

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertAll
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isNotEnabled
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import com.app.builder.App
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.data.resource.JsonResource
import com.app.builder.data.resource.loadResource
import com.app.builder.domain.translation.decodeTranslations
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.config.ConfigItem
import com.app.builder.ui.feature.config.ConfigValue

class ConfigsScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /**
     * Logs an admin in and renders the config screen with every store it needs, waiting until every section has loaded.
     *
     * @return The [ConfigsScreenStore] driving the rendered screen.
     */
    private suspend fun ComposeUiTest.setUpScreen(): ConfigsScreenStore {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val configScreenStore = store { ConfigsScreenStore(state = ConfigsScreenState(), configUseCases = authenticatedUseCases.configUseCases, authenticationUseCases = authenticatedUseCases.authenticationUseCases) }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }

        setUI { ConfigsScreen(sessionStore = sessionStore, store = configScreenStore) }

        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNode(matcher = isSelected() and hasText(text = "navigation_config")).assertIsDisplayed()
        onNodeWithTag(testTag = "config_server_tabs").assertIsDisplayed()
        onNodeWithTag(testTag = "config_flag_tabs").assertIsDisplayed()

        waitUntil { configScreenStore.state.sections.size == ConfigType.entries.size }
        onNodeWithTag(testTag = "config_sections").assertIsDisplayed()

        return configScreenStore
    }

    /**
     * Finds one entry of a section.
     *
     * @param configType The section holding the entry.
     * @param name The name of the entry.
     * @return The matching [ConfigItem].
     */
    private fun ConfigsScreenStore.item(configType: ConfigType, name: String): ConfigItem =
        state.sections.first { it.configType == configType }.items.first { it.name == name }

    /** Verifies that every section an admin is allowed to browse is stacked on the page, in config type order. */
    @Test
    fun configSections() = runUITest {
        val configScreenStore = setUpScreen()

        assertEquals(expected = ConfigType.entries.toList(), actual = configScreenStore.state.sections.map { it.configType })
        assertTrue(actual = configScreenStore.state.sections.all { it.items.isNotEmpty() })
    }

    /** Verifies that the client flags open first, that the side tabs keep the selected kind and that the kind tabs keep the selected side. */
    @Test
    fun tabsSelectTheSection() = runUITest {
        val configScreenStore = setUpScreen()
        assertEquals(expected = ConfigType.CLIENT_FLAG, actual = configScreenStore.state.selected)
        onNodeWithText(text = "config_client").assertIsSelected()
        onNodeWithText(text = "config_flags").assertIsSelected()

        onNodeWithText(text = "config_server").performClick()
        waitUntil { configScreenStore.state.selected == ConfigType.SERVER_FLAG }
        onNodeWithText(text = "config_server").assertIsSelected()

        onNodeWithText(text = "config_configs").performClick()
        waitUntil { configScreenStore.state.selected == ConfigType.SERVER_CONFIG }
        onNodeWithText(text = "config_configs").assertIsSelected()

        onNodeWithText(text = "config_client").performClick()
        waitUntil { configScreenStore.state.selected == ConfigType.CLIENT_CONFIG }
        onNodeWithText(text = "config_client").assertIsSelected()
        onNodeWithText(text = "config_configs").assertIsSelected()
    }

    /** Verifies that the client flags section reflects a toggled value update without disturbing the other sections. */
    @Test
    fun clientFlags() = runUITest {
        val configScreenStore = setUpScreen()

        val item = configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = "http")
        assertEquals(expected = ConfigValue.Toggle(value = ClientFlags.value.http), actual = item.value)

        val others = configScreenStore.state.sections.filterNot { it.configType == ConfigType.CLIENT_FLAG }

        configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.CLIENT_FLAG, item = item, value = ConfigValue.Toggle(value = false)))
        waitForIdle()

        assertEquals(expected = ConfigValue.Toggle(value = false), actual = configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = "http").value)
        assertEquals(expected = others, actual = configScreenStore.state.sections.filterNot { it.configType == ConfigType.CLIENT_FLAG })
    }

    /** Verifies that the client flags section follows a flag changed outside the screen, keeping the entry's identity. */
    @Test
    fun clientFlagsFollowOutsideChanges() = runUITest {
        val configScreenStore = setUpScreen()
        val item = configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = "http")

        val http = ClientFlags.value.http

        ClientFlags.set { it.copy(http = !http) }

        waitUntil { configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = "http").value == ConfigValue.Toggle(value = !http) }
        assertEquals(expected = item.uuid, actual = configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = "http").uuid)
    }

    /** Verifies that the client configs section reflects a form value update. */
    @Test
    fun clientConfigs() = runUITest {
        val configScreenStore = setUpScreen()

        val item = configScreenStore.item(configType = ConfigType.CLIENT_CONFIG, name = "httpConnectTimeoutMillis")
        assertEquals(expected = ConfigValue.Form(value = ClientConfigs.value.httpConnectTimeoutMillis.toString()), actual = item.value)

        configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.CLIENT_CONFIG, item = item, value = ConfigValue.Form(value = "123")))
        waitForIdle()

        assertEquals(expected = ConfigValue.Form(value = "123"), actual = configScreenStore.item(configType = ConfigType.CLIENT_CONFIG, name = "httpConnectTimeoutMillis").value)
    }

    /** Verifies that the server flags section reflects a toggled value update. */
    @Test
    fun serverFlags() = runUITest {
        val configScreenStore = setUpScreen()

        val item = configScreenStore.item(configType = ConfigType.SERVER_FLAG, name = "probe")
        assertEquals(expected = ConfigValue.Toggle(value = ServerFlags.value.probe), actual = item.value)

        configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.SERVER_FLAG, item = item, value = ConfigValue.Toggle(value = true)))
        waitForIdle()

        assertEquals(expected = ConfigValue.Toggle(value = true), actual = configScreenStore.item(configType = ConfigType.SERVER_FLAG, name = "probe").value)
    }

    /** Verifies that the server configs section reflects a form value update. */
    @Test
    fun serverConfigs() = runUITest {
        val configScreenStore = setUpScreen()

        val item = configScreenStore.item(configType = ConfigType.SERVER_CONFIG, name = "accessTokenValidity")
        assertEquals(expected = ConfigValue.Form(value = ServerConfigs.value.accessTokenValidity.toString()), actual = item.value)

        configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.SERVER_CONFIG, item = item, value = ConfigValue.Form(value = "123")))
        waitForIdle()

        assertEquals(expected = ConfigValue.Form(value = "123"), actual = configScreenStore.item(configType = ConfigType.SERVER_CONFIG, name = "accessTokenValidity").value)
    }

    /** Verifies that a non numeric form value is displayed but neither marked pending nor persisted. */
    @Test
    fun nonNumericFormValue() = runUITest {
        val configScreenStore = setUpScreen()

        val item = configScreenStore.item(configType = ConfigType.CLIENT_CONFIG, name = "httpConnectTimeoutMillis")

        configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.CLIENT_CONFIG, item = item, value = ConfigValue.Form(value = "12a")))
        waitForIdle()

        val updated = configScreenStore.item(configType = ConfigType.CLIENT_CONFIG, name = "httpConnectTimeoutMillis")
        assertEquals(expected = ConfigValue.Form(value = "12a"), actual = updated.value)
        assertFalse(actual = updated.pending)
        assertEquals(expected = ClientConfigs.initialValue, actual = ClientConfigs.value)
    }

    /** Verifies that the minimum app version is only displayed when it is newer than this app, and persisted otherwise. */
    @Test
    fun minClientVersionIsPersistedOnlyWhenNotNewerThanTheApp() = runUITest { dispatcher ->
        val configScreenStore = setUpScreen()
        val name = "minClientVersion"
        val item = configScreenStore.item(configType = ConfigType.SERVER_CONFIG, name = name)
        val newer = ConfigValue.Form(value = (App.versionNumber + 1).toString())

        configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.SERVER_CONFIG, item = item, value = newer))
        waitUntil { configScreenStore.item(configType = ConfigType.SERVER_CONFIG, name = name).value == newer }
        assertFalse(actual = configScreenStore.item(configType = ConfigType.SERVER_CONFIG, name = name).pending)

        configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.SERVER_CONFIG, item = item, value = ConfigValue.Form(value = App.versionNumber.toString())))
        dispatcher.scheduler.advanceTimeBy(delayTime = (ClientConfigs.value.inputDebounceMillis + 1).milliseconds)
        waitUntil { ServerConfigs.value.minClientVersion == App.versionNumber }
    }

    /** Verifies that an update link is persisted when it is an https address, and only displayed otherwise. */
    @Test
    fun updateLinkIsPersistedOnlyWhenValid() = runUITest { dispatcher ->
        val configScreenStore = setUpScreen()
        val name = "updateLinkAndroid"
        val item = configScreenStore.item(configType = ConfigType.SERVER_CONFIG, name = name)
        assertEquals(expected = ConfigValue.Form(value = ""), actual = item.value)

        configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.SERVER_CONFIG, item = item, value = ConfigValue.Form(value = "example.com")))
        waitUntil { configScreenStore.item(configType = ConfigType.SERVER_CONFIG, name = name).value == ConfigValue.Form(value = "example.com") }
        assertFalse(actual = configScreenStore.item(configType = ConfigType.SERVER_CONFIG, name = name).pending)

        configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.SERVER_CONFIG, item = item, value = ConfigValue.Form(value = "https://example.com")))
        dispatcher.scheduler.advanceTimeBy(delayTime = (ClientConfigs.value.inputDebounceMillis + 1).milliseconds)
        waitUntil { ServerConfigs.value.updateLinkAndroid == "https://example.com" }
    }

    /** Verifies that a user who can only read configs gets every section, disabled and ignoring edits. */
    @Test
    fun configSectionsByPermission() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.account)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.credentials)

        val configScreenStore = store { ConfigsScreenStore(state = ConfigsScreenState(), configUseCases = authenticatedUseCases.configUseCases, authenticationUseCases = authenticatedUseCases.authenticationUseCases) }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }

        setUI { ConfigsScreen(sessionStore = sessionStore, store = configScreenStore) }

        waitUntil { configScreenStore.state.sections.isNotEmpty() }

        assertEquals(expected = ConfigType.entries, actual = configScreenStore.state.sections.map { it.configType })
        assertTrue(actual = configScreenStore.state.sections.none { it.editable })
        onNodeWithText(text = "config_server").assertIsEnabled()
        onAllNodes(matcher = isToggleable()).assertAll(matcher = isNotEnabled())

        val item = configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = "http")
        configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.CLIENT_FLAG, item = item, value = ConfigValue.Toggle(value = !ClientFlags.value.http)))
        waitForIdle()

        assertEquals(expected = item, actual = configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = "http"))
    }

    /** Verifies that an admin with write permission gets every section editable. */
    @Test
    fun configSectionsEditable() = runUITest {
        val configScreenStore = setUpScreen()

        assertTrue(actual = configScreenStore.state.sections.all { it.editable })
    }

    /** Verifies that a client config form value is persisted once the input debounce has passed. */
    @Test
    fun clientConfigIsPersistedAfterTheDebounce() = runUITest { dispatcher ->
        val configScreenStore = setUpScreen()
        val item = configScreenStore.item(configType = ConfigType.CLIENT_CONFIG, name = "httpConnectTimeoutMillis")

        configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.CLIENT_CONFIG, item = item, value = ConfigValue.Form(value = "123")))
        dispatcher.scheduler.advanceTimeBy(delayTime = (ClientConfigs.value.inputDebounceMillis + 1).milliseconds)
        waitUntil { !configScreenStore.item(configType = ConfigType.CLIENT_CONFIG, name = "httpConnectTimeoutMillis").pending }

        assertEquals(expected = 123L, actual = ClientConfigs.value.httpConnectTimeoutMillis)
    }

    /** Verifies that toggling a client flag on the screen persists it once the input debounce has passed. */
    @Test
    fun clientFlagToggledOnTheScreenIsPersisted() = runUITest { dispatcher ->
        val configScreenStore = setUpScreen()
        val name = configScreenStore.state.groups(translations = emptyMap()).first().items.first().name
        val before = configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = name).value

        onAllNodes(matcher = isToggleable()).onFirst().performClick()
        waitUntil { configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = name).value != before }
        dispatcher.scheduler.advanceTimeBy(delayTime = (ClientConfigs.value.inputDebounceMillis + 1).milliseconds)
        waitUntil { !configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = name).pending }

        assertEquals(expected = ConfigValue.Toggle(value = !(before as ConfigValue.Toggle).value), actual = configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = name).value)
    }

    /** Verifies that client flags toggled one right after the other are all persisted, none undoing another. */
    @Test
    fun clientFlagsToggledTogetherAreAllPersisted() = runUITest { dispatcher ->
        val configScreenStore = setUpScreen()
        val names = listOf("jobs", "easterEggs")

        names.forEach { name ->
            val item = configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = name)
            configScreenStore.send(action = ConfigsScreenAction.UpdateValue(configType = ConfigType.CLIENT_FLAG, item = item, value = ConfigValue.Toggle(value = true)))
        }
        dispatcher.scheduler.advanceTimeBy(delayTime = (ClientConfigs.value.inputDebounceMillis + 1).milliseconds)
        waitUntil { names.none { configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = it).pending } }

        names.forEach { assertEquals(expected = ConfigValue.Toggle(value = true), actual = configScreenStore.item(configType = ConfigType.CLIENT_FLAG, name = it).value) }
        assertTrue(actual = ClientFlags.value.jobs)
        assertTrue(actual = ClientFlags.value.easterEggs)
    }

    /** Verifies that the entries of the open section are grouped by topic, in topic order, and that the search filters them by name or description until it is cleared. */
    @Test
    fun groupsAndSearch() = runUITest {
        val configScreenStore = setUpScreen()

        val groups = configScreenStore.state.groups(translations = emptyMap()).map { it.name }
        assertEquals(expected = ConfigGroup.entries.map { it.translationKey }.filter { it in groups }, actual = groups)
        assertEquals(expected = "config_group_network", actual = groups.first())
        onNodeWithTag(testTag = "config_group_network").assertIsDisplayed()
        onNodeWithTag(testTag = "config_row_http").assertIsDisplayed()

        onNodeWithTag(testTag = "config_search").performTextInput(text = "push socket")
        waitUntil { configScreenStore.state.search == "push socket" }
        assertEquals(expected = listOf("pushSocket"), actual = configScreenStore.state.groups(translations = emptyMap()).flatMap { group -> group.items.map { it.name } })
        onNodeWithTag(testTag = "config_row_http").assertDoesNotExist()

        configScreenStore.send(action = ConfigsScreenAction.Search(search = "OUTBOUND NETWORKING"))
        waitUntil { configScreenStore.state.groups(translations = emptyMap()).flatMap { group -> group.items.map { it.name } } == listOf("http") }

        configScreenStore.send(action = ConfigsScreenAction.Search(search = "no such entry"))
        waitUntil { configScreenStore.state.groups(translations = emptyMap()).isEmpty() }
        onNodeWithTag(testTag = "config_no_results").assertIsDisplayed()

        onNodeWithTag(testTag = "config_search_clear").performClick()
        waitUntil { configScreenStore.state.search.isEmpty() }
        assertEquals(expected = configScreenStore.state.section?.items?.size, actual = configScreenStore.state.groups(translations = emptyMap()).sumOf { it.items.size })
    }

    /** Verifies that every flag and config has a topic of its own, so none falls into the other group. */
    @Test
    fun everyEntryHasATopic() = runUITest {
        val configScreenStore = setUpScreen()

        configScreenStore.state.sections.forEach { section ->
            val ungrouped = section.items.map { it.name }.filter { ConfigGroup.of(configType = section.configType, name = it) == ConfigGroup.OTHER }
            assertEquals(expected = emptyList(), actual = ungrouped, message = section.configType.name)
        }
    }

    /** Verifies that every flag and config has a translated name and description in every language of the bundled translations. */
    @Test
    fun everyEntryIsTranslated() = runUITest {
        val configScreenStore = setUpScreen()
        val translations = decodeTranslations(value = loadResource(json = JsonResource.Translations).orEmpty()).orEmpty()
        val keysByLanguage = translations.groupBy(keySelector = { it.languageIso }, valueTransform = { it.key }).mapValues { it.value.toSet() }

        assertTrue(actual = keysByLanguage.isNotEmpty())
        keysByLanguage.forEach { [languageIso, keys] ->
            val missing = configScreenStore.state.sections
                .flatMap { section -> section.items.flatMap { listOf(it.translationKey, "${it.translationKey}_description") } }
                .filterNot { it in keys }
            assertEquals(expected = emptyList(), actual = missing, message = languageIso)
        }
    }

    /** Verifies that the translation key of an entry is the prefix of its config type followed by its name in snake case. */
    @Test
    fun translationKey() = runUnitTest {
        assertEquals(expected = "config_client_config_http_connect_timeout_millis", actual = ConfigType.CLIENT_CONFIG.translationKey(name = "httpConnectTimeoutMillis"))
        assertEquals(expected = "config_server_flag_probe", actual = ConfigType.SERVER_FLAG.translationKey(name = "probe"))
    }

    /** Verifies that the search also matches the translated name and description of an entry. */
    @Test
    fun searchMatchesTheTranslation() = runUITest {
        val configScreenStore = setUpScreen()
        val key = ConfigType.CLIENT_FLAG.translationKey(name = "http")
        val translations = mapOf(key to "Rede", "${key}_description" to "Ativa o tráfego")

        configScreenStore.send(action = ConfigsScreenAction.Search(search = "rede"))
        waitUntil { configScreenStore.state.search == "rede" }
        assertEquals(expected = listOf("http"), actual = configScreenStore.state.groups(translations = translations).flatMap { group -> group.items.map { it.name } })
        assertTrue(actual = configScreenStore.state.groups(translations = emptyMap()).isEmpty())

        configScreenStore.send(action = ConfigsScreenAction.Search(search = "tráfego"))
        waitUntil { configScreenStore.state.search == "tráfego" }
        assertEquals(expected = listOf("http"), actual = configScreenStore.state.groups(translations = translations).flatMap { group -> group.items.map { it.name } })
    }
}
