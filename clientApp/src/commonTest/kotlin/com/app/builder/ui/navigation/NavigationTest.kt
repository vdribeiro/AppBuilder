package com.app.builder.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.first
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.navigation3.runtime.NavBackStack
import com.app.builder.Application
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.toUuid
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.deeplink.DeepLink
import com.app.builder.domain.gateway.registry.toRegistrySchema
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.count
import com.app.builder.ui.LocalApplicationState
import com.app.builder.ui.LocalSplitScreen
import com.app.builder.ui.navigation.easteregg.MiniGame

class NavigationTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set {
            it.copy(
                http = true,
                home = true,
                login = true,
                userProfile = true,
                help = true,
                easterEggs = true,
                design = true,
                locationCapture = true,
                deviceLocations = true,
                nfc = true,
                camera = true,
                deviceFiles = true,
                audio = true,
                notifications = true,
                registries = true,
                tasks = true,
                files = true,
                timePunches = true,
                translations = true
            )
        }
    }

    /** Verifies that navigating to an unhandled screen within splash navigation falls back to the error screen. */
    @Test
    fun fallback() = runUITest {
        router.navigate(screen = Screen.Login)

        setUI {
            LoadingNavigation()
        }
        waitForIdle()
        assertEquals(expected = listOf<Screen>(Screen.Login), actual = router.backStack.toList())
        onNodeWithText(text = "feedback_title").assertExists()
    }

    /** Verifies that navigating to the splash screen keeps it on the back stack within splash navigation. */
    @Test
    fun splash() = runUITest {
        router.navigate(screen = Screen.Splash)

        setUI {
            LoadingNavigation()
        }
        waitForIdle()
        assertEquals(expected = listOf(Screen.Splash), actual = router.backStack.toList())
    }

    /** Verifies that navigating to the login screen keeps it on the back stack within unauthenticated navigation. */
    @Test
    fun unauthenticated() = runUITest {
        val useCases = dependency.get().userGraph.useCases
        router.navigate(screen = Screen.Login)

        setUI {
            UnauthenticatedNavigation(useCases = useCases)
        }
        waitForIdle()
        assertEquals(expected = listOf(Screen.Login), actual = router.backStack.toList())
    }

    /** Verifies that navigating to the task list screen keeps it on the back stack within authenticated navigation. */
    @Test
    fun authenticated() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        router.navigate(screen = Screen.TaskList)

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
        }
        waitForIdle()
        assertEquals(expected = listOf(Screen.TaskList), actual = router.backStack.toList())
    }

    /** Verifies that navigating to the help screen within unauthenticated navigation falls back to the error screen. */
    @Test
    fun helpFallsBackToErrorScreenWhenUnauthenticated() = runUITest {
        val useCases = dependency.get().userGraph.useCases
        router.navigate(screen = Screen.Help)

        setUI {
            UnauthenticatedNavigation(useCases = useCases)
        }
        waitForIdle()

        assertEquals(expected = listOf<Screen>(Screen.Help), actual = router.backStack.toList())
        onNodeWithText(text = "feedback_title").assertExists()
    }

    /** Verifies that navigating to the help screen while the help client flag is disabled falls back to the error screen. */
    @Test
    fun helpFallsBackToErrorScreenWhenDisabled() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        ClientFlags.set { it.copy(help = false) }
        router.navigate(screen = Screen.Help)

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
        }
        waitForIdle()

        assertEquals(expected = listOf<Screen>(Screen.Help), actual = router.backStack.toList())
        onNodeWithText(text = "feedback_title").assertExists()
    }

    /** Verifies that disabling the client flag of the screen being shown falls back to the error screen. */
    @Test
    fun fallBackToErrorScreenWhenFlagIsDisabledWhileShowing() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        router.navigate(screen = Screen.Help)

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
        }
        waitForIdle()
        assertEquals(expected = listOf(Screen.Help), actual = router.backStack.toList())

        ClientFlags.set { it.copy(help = false) }
        waitForIdle()

        assertEquals(expected = listOf<Screen>(Screen.Help), actual = router.backStack.toList())
        onNodeWithText(text = "feedback_title").assertExists()
    }

    /** Verifies that navigating to the login screen while the login client flag is disabled falls back to the error screen. */
    @Test
    fun fallBackToErrorScreen() = runUITest {
        val useCases = dependency.get().userGraph.useCases
        ClientFlags.set { it.copy(login = false) }
        router.navigate(screen = Screen.Login)

        setUI {
            UnauthenticatedNavigation(useCases = useCases)
        }
        waitForIdle()

        assertEquals(expected = listOf<Screen>(Screen.Login), actual = router.backStack.toList())
        onNodeWithText(text = "feedback_title").assertExists()
    }

    /** Verifies that every route registered by authenticated navigation renders without falling back to the error screen. */
    @Test
    fun everyAuthenticatedRouteRenders() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.taskUseCases.upsertTask(task = FakeData.task)
        ClientFlags.set { it.copy(locationCapture = true, deviceLocations = true, notifications = true, jobs = true) }
        val screens = listOf(
            Screen.Configs,
            Screen.Home,
            Screen.DesignComponents,
            Screen.DesignFeatures,
            Screen.DesignColors,
            Screen.DesignShapes,
            Screen.DesignTypography,
            Screen.UserProfile,
            Screen.ChangePassword,
            Screen.ChangePin,
            Screen.Jobs,
            Screen.Help,
            Screen.EasterEgg,
            Screen.UserList,
            Screen.DeviceLocationList,
            Screen.NFC,
            Screen.Camera,
            Screen.DeviceFiles,
            Screen.Audio,
            Screen.Push,
            Screen.TaskList,
            Screen.TaskDetail(uuid = FakeData.task.uuid.toString()),
            Screen.FileList,
            Screen.FileDetail(uuid = FakeData.file.uuid.toString()),
        )
        router.navigate(screen = screens.first())

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
        }

        screens.forEach { screen ->
            router.navigate(screen = screen, option = Router.NavOption.CLEAR)
            waitForIdle()
            assertEquals(expected = listOf(screen), actual = router.backStack.toList())
        }
    }

    /** Verifies that the entity, device location, translation and game routes registered by authenticated navigation render without falling back to the error screen. */
    @Test
    fun everyEntityRouteRenders() = runUITest {
        ClientFlags.set { it.copy(buildings = true, equipments = true, materials = true, timePunchReports = true, registryReports = true) }
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val screens = listOf(
            Screen.Translations,
            Screen.EasterEggGame(game = MiniGame.STACKER),
            Screen.RegistryList,
            Screen.RegistryReport,
            Screen.UserDetail(uuid = uuid().toString(), new = true),
            Screen.Account(uuid = FakeData.adminUser.uuid.toString()),
            Screen.TimePunchList,
            Screen.TimePunchDetail(uuid = uuid().toString(), new = true),
            Screen.TimePunchReport,
            Screen.BuildingList,
            Screen.BuildingDetail(uuid = uuid().toString(), new = true),
            Screen.EquipmentList,
            Screen.EquipmentDetail(uuid = uuid().toString(), new = true),
            Screen.MaterialList,
            Screen.MaterialDetail(uuid = uuid().toString(), new = true),
            Screen.DeviceLocationDetail(uuid = uuid().toString()),
        )
        router.navigate(screen = screens.first())

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
        }

        screens.forEach { screen ->
            router.navigate(screen = screen, option = Router.NavOption.CLEAR)
            waitForIdle()
            assertEquals(expected = listOf(screen), actual = router.backStack.toList())
        }
    }

    /** Verifies that the task list's add action opens a new task in edit mode, that saving stores it, and that the task detail's delete action marks it deleted. */
    @Test
    fun taskRoutesAddAndDelete() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        router.navigate(screen = Screen.TaskList)

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
        }
        waitForIdle()

        onNodeWithTag(testTag = "action_add").performClick()
        waitUntil { router.backStack.lastOrNull() is Screen.TaskDetail }
        val screen = assertIs<Screen.TaskDetail>(value = router.backStack.last())
        assertTrue(actual = screen.new)
        val taskUuid = screen.uuid.toUuid()!!
        waitForIdle()

        onNodeWithTag(testTag = "action_save").performClick()
        authenticatedUseCases.taskUseCases.observeTask(uuid = taskUuid).first { it != null }
        waitForIdle()

        onNodeWithTag(testTag = "action_delete").performClick()
        authenticatedUseCases.taskUseCases.observeTask(uuid = taskUuid).first { it?.deletedAt != null }
    }

    /** Verifies that, on a split screen, the task detail's top bar keeps the list filters and that they apply to the list beside it. */
    @Test
    fun splitTaskDetailShowsListFilters() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val deletedTask = FakeData.task.copy(uuid = Uuid.random(), title = "Deleted", deletedAt = FakeData.task.modifiedAt)
        authenticatedUseCases.taskUseCases.upsertTask(task = FakeData.task)
        authenticatedUseCases.taskUseCases.upsertTask(task = deletedTask)
        router.navigate(screen = Screen.TaskList)
        router.navigate(screen = Screen.TaskDetail(uuid = FakeData.task.uuid.toString()))

        setUI {
            CompositionLocalProvider(value = LocalSplitScreen provides true) {
                AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
            }
        }
        waitUntil { onAllNodesWithTag(testTag = "task_row_0").fetchSemanticsNodes().isNotEmpty() }
        onNodeWithTag(testTag = "task_row_1").assertDoesNotExist()

        onNodeWithTag(testTag = "action_expand").performClick()
        onNodeWithTag(testTag = "action_search").assertIsDisplayed()
        onNodeWithTag(testTag = "action_show_deleted").assertIsDisplayed().performClick()
        waitUntil { onAllNodesWithTag(testTag = "task_row_1").fetchSemanticsNodes().isNotEmpty() }
    }

    /** Verifies that, on a split screen, expanding the filters on the task detail keeps them expanded on the list once the detail is closed, and the other way round. */
    @Test
    fun splitTaskFiltersStayExpanded() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.taskUseCases.upsertTask(task = FakeData.task)
        router.navigate(screen = Screen.TaskList)
        router.navigate(screen = Screen.TaskDetail(uuid = FakeData.task.uuid.toString()))

        setUI {
            CompositionLocalProvider(value = LocalSplitScreen provides true) {
                AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
            }
        }
        waitForIdle()
        onNodeWithTag(testTag = "action_search").assertDoesNotExist()

        onNodeWithTag(testTag = "action_expand").performClick()
        onNodeWithTag(testTag = "action_search").assertIsDisplayed()

        router.back()
        waitForIdle()
        assertEquals(expected = listOf(Screen.TaskList), actual = router.backStack.toList())
        onNodeWithTag(testTag = "action_search").assertIsDisplayed()

        onNodeWithTag(testTag = "action_expand").performClick()
        onNodeWithTag(testTag = "action_search").assertDoesNotExist()

        router.navigate(screen = Screen.TaskDetail(uuid = FakeData.task.uuid.toString()))
        waitForIdle()
        onNodeWithTag(testTag = "action_expand").assertIsDisplayed()
        onNodeWithTag(testTag = "action_search").assertDoesNotExist()
    }

    /** Verifies that, on a split screen, a search typed on the task detail stays open with its query on the list once the detail is closed. */
    @Test
    fun splitTaskSearchStaysOpen() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.taskUseCases.upsertTask(task = FakeData.task)
        router.navigate(screen = Screen.TaskList)
        router.navigate(screen = Screen.TaskDetail(uuid = FakeData.task.uuid.toString()))
        AppFile.taskPreferences.cache()

        setUI {
            CompositionLocalProvider(value = LocalSplitScreen provides true) {
                AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
            }
        }
        waitForIdle()

        onNodeWithTag(testTag = "action_expand").performClick()
        onNodeWithTag(testTag = "action_search").performClick()
        onNodeWithTag(testTag = "action_search_input").performTextInput(text = "query")
        waitUntil { AppFile.taskPreferences.cachedValue?.search == "query" }

        router.back()
        waitForIdle()
        assertEquals(expected = listOf(Screen.TaskList), actual = router.backStack.toList())
        onNodeWithTag(testTag = "action_search_input").assertTextContains(value = "query")

        onNodeWithTag(testTag = "action_search_close").performClick()
        onNodeWithTag(testTag = "action_search").assertIsDisplayed()
        waitUntil { AppFile.taskPreferences.cachedValue?.search == "" }
    }

    /** Verifies that, on a split screen, the registry detail's top bar keeps the list filters and that they apply to the list beside it. */
    @Test
    fun splitRegistryDetailShowsListFilters() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val registryDao = dependency.get()
            .database
            .registryQueries
        val otherRegistry = FakeData.registry.copy(requestUuid = Uuid.random(), model = "Galaxy S24")
        registryDao.upsertRegistry(Registry = FakeData.registry.toRegistrySchema())
        registryDao.upsertRegistry(Registry = otherRegistry.toRegistrySchema())
        router.navigate(screen = Screen.RegistryList)
        router.navigate(screen = Screen.RegistryDetail(uuid = FakeData.registry.requestUuid.toString()))

        setUI {
            CompositionLocalProvider(value = LocalSplitScreen provides true) {
                AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
            }
        }
        // Registry cards are taller than the screen, so the list row count is checked rather than each card.
        waitUntil { runCatching { onNodeWithTag(testTag = "registry_list").count(count = 2) }.isSuccess }

        onNodeWithTag(testTag = "action_expand").performClick()
        onNodeWithTag(testTag = "action_show_deleted").assertDoesNotExist()
        onNodeWithTag(testTag = "action_search").assertIsDisplayed().performClick()
        onNodeWithTag(testTag = "action_search_input").performTextInput(text = otherRegistry.model)
        waitUntil { runCatching { onNodeWithTag(testTag = "registry_list").count(count = 1) }.isSuccess }
    }

    /** Verifies that the design routes navigate between their sections and back to the app's authenticated landing screen, each on top of the back stack. */
    @Test
    fun designRoutesNavigate() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        router.navigate(screen = Screen.DesignComponents)

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
        }
        waitForIdle()

        val opened = mutableListOf<Any>(Screen.DesignComponents)
        mapOf(
            "navigation_design_colors" to Screen.DesignColors,
            "navigation_design_shapes" to Screen.DesignShapes,
            "navigation_design_typography" to Screen.DesignTypography,
            "navigation_design_components" to Screen.DesignComponents,
            "navigation_design_features" to Screen.DesignFeatures,
            "navigation_app" to authenticatedScreen,
        ).forEach { [text, screen] ->
            onNodeWithText(text = text).performClick()
            waitForIdle()
            opened.add(element = screen)

            assertEquals(expected = opened, actual = router.backStack.toList<Any>(), message = text)
        }
    }

    /** Verifies that going back to a list is rendered when the same list is lower in the back stack beside one of its details, in a narrow and in a wide window. */
    @Test
    fun backToAListShownBesideADetailBelowIsRendered() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.taskUseCases.upsertTask(task = FakeData.task)
        var splitScreen by mutableStateOf(value = false)
        router.navigate(screen = Screen.Home)

        setUI {
            CompositionLocalProvider(LocalSplitScreen provides splitScreen) {
                AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
            }
        }
        waitForIdle()

        listOf(false, true).forEach { split ->
            splitScreen = split
            router.navigate(screen = Screen.Home, option = Router.NavOption.CLEAR)
            waitForIdle()

            router.navigate(screen = Screen.TaskList)
            waitForIdle()
            router.navigate(screen = Screen.TaskDetail(uuid = FakeData.task.uuid.toString()), option = Router.NavOption.REPLACE_LAST)
            waitForIdle()
            router.navigate(screen = Screen.TaskList)
            waitForIdle()
            router.navigate(screen = Screen.Configs)
            waitForIdle()
            router.back()
            waitForIdle()

            assertEquals(expected = Screen.TaskList, actual = router.backStack.lastOrNull(), message = "split=$split")
            onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
            onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
            onNodeWithTag(testTag = "task_list").assertIsDisplayed()
        }
    }

    /** Verifies that a back stack holding duplicate and circular screens renders and pops back without crashing. */
    @Test
    fun duplicateScreensRenderAndPop() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        authenticatedUseCases.taskUseCases.upsertTask(task = FakeData.task)
        val detail = Screen.TaskDetail(uuid = FakeData.task.uuid.toString())
        val screens = listOf(Screen.Configs, Screen.TaskList, detail, Screen.TaskList, detail, Screen.Configs, Screen.Configs)
        router.navigate(screen = screens.first())

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = FakeData.adminAccount)
        }
        waitForIdle()

        screens.drop(n = 1).forEach { screen ->
            router.navigate(screen = screen)
            waitForIdle()
        }
        assertEquals(expected = screens, actual = router.backStack.toList())

        (screens.size - 1 downTo 1).forEach { size ->
            router.back()
            waitForIdle()
            assertEquals(expected = screens.take(n = size), actual = router.backStack.toList())
        }
    }

    /** Verifies that the unauthenticated landing screen prefers home, then login, then the error screen. */
    @Test
    fun unauthenticatedLandingScreen() = runUnitTest {
        assertEquals(expected = Screen.Home, actual = unauthenticatedScreen)
        ClientFlags.set { it.copy(home = false) }
        assertEquals(expected = Screen.Login, actual = unauthenticatedScreen)
        ClientFlags.set { it.copy(login = false) }
        assertEquals(expected = Screen.Error(error = true), actual = unauthenticatedScreen)
    }

    /** Verifies that the authenticated landing screen prefers home, then the user profile, then the error screen. */
    @Test
    fun authenticatedLandingScreen() = runUnitTest {
        assertEquals(expected = Screen.Home, actual = authenticatedScreen)
        ClientFlags.set { it.copy(home = false) }
        assertEquals(expected = Screen.UserProfile, actual = authenticatedScreen)
        ClientFlags.set { it.copy(userProfile = false) }
        assertEquals(expected = Screen.Error(error = true), actual = authenticatedScreen)
    }

    /** Verifies that unauthenticated navigation without use cases only offers the error screen. */
    @Test
    fun unauthenticatedWithoutUseCasesFallsBack() = runUITest {
        router.navigate(screen = Screen.Login)

        setUI {
            UnauthenticatedNavigation(useCases = null)
        }
        waitForIdle()

        assertEquals(expected = listOf<Screen>(Screen.Login), actual = router.backStack.toList())
        onNodeWithText(text = "feedback_title").assertExists()
    }

    /** Verifies that authenticated navigation without use cases only offers the error screen. */
    @Test
    fun authenticatedWithoutUseCasesFallsBack() = runUITest {
        router.navigate(screen = Screen.TaskList)

        setUI {
            AuthenticatedNavigation(useCases = null, account = null)
        }
        waitForIdle()

        assertEquals(expected = listOf<Screen>(Screen.TaskList), actual = router.backStack.toList())
        onNodeWithText(text = "feedback_title").assertExists()
    }

    /** Verifies that the task screens tell an account without the task permission that it has no access, in place of their content and of the error screen. */
    @Test
    fun taskScreensNeedTheTaskPermission() = runUITest {
        val account = FakeData.adminAccount.copy(permissions = FakeData.adminAccount.permissions - PermissionType.TASK)
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
        router.navigate(screen = Screen.TaskList)

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = account)
        }
        waitForIdle()

        assertEquals(expected = listOf<Screen>(Screen.TaskList), actual = router.backStack.toList())
        onNodeWithTag(testTag = "no_access").assertExists()
        onNodeWithText(text = "feedback_title").assertDoesNotExist()
    }

    /** Verifies that a building detail opened by a link tells an account without the building permission that it has no access. */
    @Test
    fun linkedDetailNeedsItsPermission() = runUITest {
        val account = FakeData.adminAccount.copy(permissions = FakeData.adminAccount.permissions - PermissionType.BUILDING)
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
        ClientFlags.set { it.copy(buildings = true) }
        router.navigate(screen = Screen.BuildingDetail(uuid = FakeData.building.uuid.toString()))

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = account)
        }
        waitForIdle()

        onNodeWithTag(testTag = "no_access").assertExists()
    }

    /** Verifies that removing the permission of the screen being shown replaces its content with the no access message, keeping the back stack, and that granting it again brings the content back. */
    @Test
    fun removingThePermissionWhileShowingTellsThereIsNoAccess() = runUITest {
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        var account by mutableStateOf(value = FakeData.adminAccount)
        router.navigate(screen = Screen.TaskList)

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = account)
        }
        waitForIdle()
        onNodeWithTag(testTag = "no_access").assertDoesNotExist()

        account = FakeData.adminAccount.copy(permissions = FakeData.adminAccount.permissions - PermissionType.TASK)
        waitForIdle()
        assertEquals(expected = listOf<Screen>(Screen.TaskList), actual = router.backStack.toList())
        onNodeWithTag(testTag = "no_access").assertExists()

        account = FakeData.adminAccount
        waitForIdle()
        onNodeWithTag(testTag = "no_access").assertDoesNotExist()
    }

    /** Verifies that going back from a screen the account has no access to leaves the screens of the same permission below it, returning to the screen before them, and opens the home screen when no other screen remains. */
    @Test
    fun backFromNoAccessLeavesTheScreensWithoutAccess() = runUITest {
        ClientFlags.set { it.copy(home = true) }
        val account = FakeData.adminAccount.copy(permissions = FakeData.adminAccount.permissions - PermissionType.TASK)
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
        router.set(screens = listOf(Screen.TaskList, Screen.TaskDetail(uuid = FakeData.task.uuid.toString())))

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = account)
        }
        waitForIdle()
        waitUntil { onAllNodesWithTag(testTag = "no_access").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithTag(testTag = "action_back").onLast().performClick()
        waitUntil { router.backStack.toList() == listOf<Screen>(Screen.Home) }

        router.set(screens = listOf(Screen.UserProfile, Screen.TaskList, Screen.TaskDetail(uuid = FakeData.task.uuid.toString())))
        waitForIdle()
        waitUntil { onAllNodesWithTag(testTag = "no_access").fetchSemanticsNodes().isNotEmpty() }
        onAllNodesWithTag(testTag = "action_back").onFirst().performClick()
        waitUntil { router.backStack.toList() == listOf<Screen>(Screen.UserProfile) }
    }

    /** Verifies that the user screens open for an account without the user permission, which still gets its own user. */
    @Test
    fun userScreensNeedNoUserPermission() = runUITest {
        val account = FakeData.adminAccount.copy(permissions = FakeData.adminAccount.permissions - PermissionType.USER)
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = account)
            .useCases
        router.navigate(screen = Screen.UserDetail(uuid = account.userUuid.toString()))

        setUI {
            AuthenticatedNavigation(useCases = authenticatedUseCases, account = account)
        }
        waitForIdle()

        onNodeWithText(text = "feedback_title").assertDoesNotExist()
    }

    /** Verifies that each deep link replaces the back stack of an authenticated session with the screens leading to its entity. */
    @Test
    fun deepLinksSetTheBackStack() = runUITest {
        val uuid = Uuid.random()
        val expectations = listOf(
            DeepLink.Entity(entityUuid = null, entityType = EntityType.CLIENT_FLAG) to listOf(Screen.Configs),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.CLIENT_CONFIG) to listOf(Screen.Configs),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.SERVER_FLAG) to listOf(Screen.Configs),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.SERVER_CONFIG) to listOf(Screen.Configs),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.REGISTRY) to listOf(Screen.RegistryList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.REGISTRY) to listOf(Screen.RegistryList, Screen.RegistryDetail(uuid = uuid.toString())),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.NOTIFICATION) to listOf(Screen.Push),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.TRANSLATION) to listOf(Screen.Translations),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.ACCOUNT) to listOf(Screen.UserList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.ACCOUNT) to listOf(Screen.UserList, Screen.UserDetail(uuid = uuid.toString()), Screen.Account(uuid = uuid.toString())),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.USER) to listOf(Screen.UserList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.USER) to listOf(Screen.UserList, Screen.UserDetail(uuid = uuid.toString())),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.DEVICE_LOCATION) to listOf(Screen.DeviceLocationList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.DEVICE_LOCATION) to listOf(Screen.DeviceLocationList, Screen.DeviceLocationDetail(uuid = uuid.toString())),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.TASK) to listOf(Screen.TaskList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.TASK) to listOf(Screen.TaskList, Screen.TaskDetail(uuid = uuid.toString())),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.FILE) to listOf(Screen.FileList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.FILE) to listOf(Screen.FileList, Screen.FileDetail(uuid = uuid.toString())),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.TIME_PUNCH) to listOf(Screen.TimePunchList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.TIME_PUNCH) to listOf(Screen.TimePunchList, Screen.TimePunchDetail(uuid = uuid.toString())),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.BUILDING) to listOf(Screen.BuildingList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.BUILDING) to listOf(Screen.BuildingList, Screen.BuildingDetail(uuid = uuid.toString())),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.EQUIPMENT) to listOf(Screen.EquipmentList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.EQUIPMENT) to listOf(Screen.EquipmentList, Screen.EquipmentDetail(uuid = uuid.toString())),
            DeepLink.Entity(entityUuid = null, entityType = EntityType.MATERIAL) to listOf(Screen.MaterialList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.MATERIAL) to listOf(Screen.MaterialList, Screen.MaterialDetail(uuid = uuid.toString())),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.BUILDING_EQUIPMENT) to listOf(Screen.BuildingList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.BUILDING_MATERIAL) to listOf(Screen.BuildingList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.BUILDING_USER) to listOf(Screen.BuildingList),
            DeepLink.Entity(entityUuid = uuid, entityType = EntityType.EQUIPMENT_USER) to listOf(Screen.EquipmentList),
        )
        router.navigate(screen = Screen.Home)

        setUI(compositionValues = listOf(LocalApplicationState provides Application.State.AUTHENTICATED)) { DeepLinks() }

        expectations.forEach { [deepLink, backStack] ->
            router.navigate(screen = Screen.Home, option = Router.NavOption.CLEAR)
            waitForIdle()
            DeepLink.send(deepLink = deepLink)
            waitUntil { router.backStack.toList() == backStack }
        }
    }

    /**
     * Verifies that a deep link received while loading is kept, that it opens the login screen while unauthenticated,
     * and that only the newest deep link is applied to the authenticated router.
     */
    @Test
    fun deepLinkWaitsForAuthentication() = runUITest {
        val uuid = Uuid.random()
        val authenticatedRouter: Router = Navigator(backStack = NavBackStack())
        var appState by mutableStateOf(value = Application.State.LOADING)
        router.navigate(screen = Screen.Home)
        authenticatedRouter.navigate(screen = Screen.Home)

        setUI {
            CompositionLocalProvider(
                LocalApplicationState provides appState,
                LocalRouter provides if (appState == Application.State.AUTHENTICATED) authenticatedRouter else router,
            ) {
                DeepLinks()
            }
        }

        DeepLink.send(deepLink = DeepLink.Entity(entityUuid = null, entityType = EntityType.TASK))
        waitForIdle()
        assertEquals(expected = listOf<Screen>(Screen.Home), actual = router.backStack.toList())

        appState = Application.State.UNAUTHENTICATED
        waitForIdle()
        waitUntil { router.backStack.toList() == listOf(Screen.Home, Screen.Login) }

        DeepLink.send(deepLink = DeepLink.Entity(entityUuid = uuid, entityType = EntityType.BUILDING))
        waitForIdle()
        assertEquals(expected = listOf(Screen.Home, Screen.Login), actual = router.backStack.toList())

        appState = Application.State.AUTHENTICATED
        waitForIdle()
        waitUntil { authenticatedRouter.backStack.toList() == listOf(Screen.BuildingList, Screen.BuildingDetail(uuid = uuid.toString())) }
        assertEquals(expected = listOf(Screen.Home, Screen.Login), actual = router.backStack.toList())
    }

    /** Verifies that an account or a login deep link received while unauthenticated opens the login screen and is not applied once authenticated, the account link being consumed at once and the login link left for the login screen. */
    @Test
    fun accountDeepLinkOpensLoginWhileUnauthenticated() = runUITest {
        val authenticatedRouter: Router = Navigator(backStack = NavBackStack())
        var appState by mutableStateOf(value = Application.State.UNAUTHENTICATED)
        router.navigate(screen = Screen.Home)
        authenticatedRouter.navigate(screen = Screen.Home)

        setUI {
            CompositionLocalProvider(
                LocalApplicationState provides appState,
                LocalRouter provides if (appState == Application.State.AUTHENTICATED) authenticatedRouter else router,
            ) {
                DeepLinks()
            }
        }

        DeepLink.send(deepLink = DeepLink.Entity(entityUuid = Uuid.random(), entityType = EntityType.ACCOUNT))
        waitUntil { router.backStack.toList() == listOf(Screen.Home, Screen.Login) }
        waitUntil { DeepLink.deepLink.value == null }

        router.back()
        val login = DeepLink.Login(userUuid = Uuid.random(), secret = "secret")
        DeepLink.send(deepLink = login)
        waitUntil { router.backStack.toList() == listOf(Screen.Home, Screen.Login) }
        waitForIdle()
        assertEquals(expected = login, actual = DeepLink.deepLink.value)

        appState = Application.State.AUTHENTICATED
        waitForIdle()
        waitUntil { DeepLink.deepLink.value == null }
        assertEquals(expected = listOf<Screen>(Screen.Home), actual = authenticatedRouter.backStack.toList())
    }

    /** Verifies that a login deep link received while authenticated is consumed and leaves the backstack as it is. */
    @Test
    fun loginDeepLinkIsIgnoredWhileAuthenticated() = runUITest {
        router.navigate(screen = Screen.Home)

        setUI(compositionValues = listOf(LocalApplicationState provides Application.State.AUTHENTICATED)) { DeepLinks() }

        DeepLink.send(deepLink = DeepLink.Login(userUuid = Uuid.random(), secret = "secret"))
        waitUntil { DeepLink.deepLink.value == null }
        assertEquals(expected = listOf<Screen>(Screen.Home), actual = router.backStack.toList())
    }

    /** Verifies that a deep link received while unauthenticated is kept without opening the login screen when the login flag is off. */
    @Test
    fun deepLinkDoesNotOpenLoginWhenItsFlagIsOff() = runUITest {
        ClientFlags.set { it.copy(login = false) }
        router.navigate(screen = Screen.Home)

        setUI(compositionValues = listOf(LocalApplicationState provides Application.State.UNAUTHENTICATED)) { DeepLinks() }

        DeepLink.send(deepLink = DeepLink.Entity(entityUuid = null, entityType = EntityType.TASK))
        waitForIdle()
        assertEquals(expected = listOf<Screen>(Screen.Home), actual = router.backStack.toList())
    }
}
