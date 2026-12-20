package com.app.builder.ui.navigation.timepunch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Instant
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextReplacement
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.security.uuid
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.user.User
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.component.link.LinkPickerStore
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.timepunch.translationKey
import com.app.builder.ui.feature.user.UserItem
import com.app.builder.ui.feature.user.userLinkPickerStore
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen

class WorkingHoursReportScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, timePunchReports = true, timePunches = true, deviceLocations = true) }
    }

    /** The start of the reported range, half a minute into its minute. */
    private val from = Instant.parse(input = "2020-01-01T00:00:30Z")

    /** The end of the reported range. */
    private val to = Instant.parse(input = "2020-01-08T00:00:00Z")

    /** The device location recorded with the first time punch of the admin user. */
    private val deviceLocation = FakeData.deviceLocation.copy(userUuid = FakeData.adminUser.uuid)

    /** The time punches of the admin user: a shift of eight hours across midnight, then a shift of sixteen and a half hours. */
    private val timePunches = listOf(
        TimePunch(userUuid = FakeData.adminUser.uuid, time = Instant.parse(input = "2020-01-01T22:00:00Z"), deviceLocationUuid = deviceLocation.uuid),
        TimePunch(userUuid = FakeData.adminUser.uuid, time = Instant.parse(input = "2020-01-02T06:00:00Z")),
        TimePunch(userUuid = FakeData.adminUser.uuid, time = Instant.parse(input = "2020-01-03T22:00:00Z")),
        TimePunch(userUuid = FakeData.adminUser.uuid, time = Instant.parse(input = "2020-01-04T14:30:00Z")),
    )

    /**
     * Logs the admin in, then stores [deviceLocation] and [timePunches].
     *
     * @return The admin's [UseCases].
     */
    private suspend fun storedTimePunchesUseCases(): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = deviceLocation)
        timePunches.forEach { useCases.timePunchUseCases.upsertTimePunch(timePunch = it) }
        return useCases
    }

    /**
     * Renders the working hours report screen over the range between [from] and [to] with a single user picker, as the time punch entry provider does.
     *
     * @param useCases The use cases backing the stores.
     * @return The [WorkingHoursReportScreenStore] and the user picker store rendered.
     */
    private fun ComposeUiTest.setWorkingHoursReportScreen(useCases: UseCases): Pair<WorkingHoursReportScreenStore, LinkPickerStore<User, UserItem>> {
        val store = store {
            WorkingHoursReportScreenStore(
                state = WorkingHoursReportScreenState(from = from, to = to),
                timePunchUseCases = useCases.timePunchUseCases,
                deviceLocationUseCases = useCases.deviceLocationUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases
            )
        }
        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = useCases.authenticationUseCases) }
        val filtersStore = store { FiltersStore(state = FiltersState()) }
        val userFiltersStore = store { FiltersStore(state = FiltersState()) }
        val userPickerStore = store { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) }

        setUI {
            WorkingHoursReportScreen(
                sessionStore = sessionStore,
                filtersStore = filtersStore,
                userFiltersStore = userFiltersStore,
                userPickerStore = userPickerStore,
                store = store,
            )
        }

        return store to userPickerStore
    }

    /** Verifies that the report is for the current user at first, and shows the total, each shift with its duration and locations, and a warning on the shift longer than eight hours. */
    @Test
    fun workingHoursReportScreen() = runUITest {
        val [store, _] = setWorkingHoursReportScreen(useCases = storedTimePunchesUseCases())

        waitUntil { store.state.shifts.size == 2 && store.state.userName != null && store.state.shifts.first().startLocation != null }
        assertEquals(expected = FakeData.adminUser.uuid, actual = store.state.userUuid)
        assertEquals(expected = "24h 30m", actual = store.state.total)
        assertEquals(expected = listOf("8h 0m", "16h 30m"), actual = store.state.shifts.map { it.duration })
        assertEquals(expected = listOf(false, true), actual = store.state.shifts.map { it.warning })
        assertEquals(expected = "${deviceLocation.latitude}, ${deviceLocation.longitude}", actual = store.state.shifts.first().startLocation)
        assertNull(actual = store.state.shifts.first().endLocation)

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNodeWithText(text = FakeData.adminUser.name).assertIsDisplayed()
        onNodeWithText(text = "24h 30m").assertIsDisplayed()
        onNode(matcher = hasScrollToNodeAction() and hasAnyAncestor(matcher = hasTestTag(testTag = "working_hours_report"))).performScrollToNode(matcher = hasTestTag(testTag = "working_hours_shift_1"))
        onNodeWithTag(testTag = "working_hours_shift_warning_1", useUnmergedTree = true).assertIsDisplayed()
        onNodeWithTag(testTag = "working_hours_shift_warning_0", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(testTag = "working_hours_empty").assertDoesNotExist()
    }

    /** Verifies that the report button of the top action bar closes the report. */
    @Test
    fun reportButtonClosesTheReport() = runUITest {
        router.navigate(screen = Screen.TimePunchList, option = Router.NavOption.ADD)
        router.navigate(screen = Screen.TimePunchReport, option = Router.NavOption.ADD)
        setWorkingHoursReportScreen(useCases = storedTimePunchesUseCases())

        onNodeWithTag(testTag = "action_report").assertIsDisplayed().performClick()
        waitUntil { router.backStack.size == 1 }
        assertEquals(expected = listOf<Screen>(Screen.TimePunchList), actual = router.backStack.toList())
    }

    /** Verifies that a shift tells the warning of the time punch that starts it, and that showing only the shifts with warnings hides the others and keeps the total. */
    @Test
    fun shiftsWithWarnings() = runUITest {
        val useCases = storedTimePunchesUseCases()
        useCases.timePunchUseCases.upsertTimePunch(timePunch = timePunches.first().copy(warning = TimePunch.Warning.LOCATION_UNKNOWN))
        val [store, _] = setWorkingHoursReportScreen(useCases = useCases)

        waitUntil { store.state.shifts.size == 2 && store.state.shifts.first().startWarning != null }
        assertEquals(expected = listOf(TimePunch.Warning.LOCATION_UNKNOWN.translationKey, null), actual = store.state.shifts.map { it.startWarning })
        assertEquals(expected = listOf(null, null), actual = store.state.shifts.map { it.endWarning })
        onNodeWithTag(testTag = "working_hours_shift_warning_0", useUnmergedTree = true).assertExists()

        onNodeWithTag(testTag = "working_hours_max_shift").performTextReplacement(text = "")
        waitUntil { store.state.shifts.none { it.warning } }
        store.send(action = WorkingHoursReportScreenAction.ChangeOnlyWarnings(onlyWarnings = true))
        waitUntil { store.state.shifts.size == 1 }
        assertEquals(expected = "8h 0m", actual = store.state.shifts.single().duration)
        assertEquals(expected = "24h 30m", actual = store.state.total)
        onNodeWithTag(testTag = "working_hours_only_warnings").assertExists()
    }

    /** Verifies that the longest shift allowed changes the shifts with a warning, takes only whole hours, and gives no warning while empty. */
    @Test
    fun changeMaxShiftHours() = runUITest {
        val [store, _] = setWorkingHoursReportScreen(useCases = storedTimePunchesUseCases())

        waitUntil { store.state.shifts.map { it.warning } == listOf(false, true) }
        onNodeWithTag(testTag = "working_hours_max_shift").performTextReplacement(text = "4")
        waitUntil { store.state.shifts.map { it.warning } == listOf(true, true) }

        onNodeWithTag(testTag = "working_hours_max_shift").performTextReplacement(text = "4.5")
        waitForIdle()
        assertEquals(expected = 4, actual = store.state.maxShiftHours)

        onNodeWithTag(testTag = "working_hours_max_shift").performTextReplacement(text = "")
        waitUntil { store.state.maxShiftHours == null && store.state.shifts.none { it.warning } }
        assertEquals(expected = "24h 30m", actual = store.state.total)
    }

    /** Verifies that the start and the end of the range open their pickers, which change them when confirmed, and that the report follows the range. */
    @Test
    fun changeRange() = runUITest {
        val useCases = storedTimePunchesUseCases()
        val [store, _] = setWorkingHoursReportScreen(useCases = useCases)

        waitUntil { store.state.shifts.size == 2 }
        onNodeWithTag(testTag = "working_hours_from").performClick()
        onNodeWithText(text = "report_working_hours_picker_apply").assertIsDisplayed().performClick()
        waitUntil { store.state.from == Instant.parse(input = "2020-01-01T00:00:00Z") }

        onNodeWithTag(testTag = "working_hours_to").performClick()
        onNodeWithText(text = "report_working_hours_picker_cancel").assertIsDisplayed().performClick()
        waitForIdle()
        assertEquals(expected = to, actual = store.state.to)

        store.send(action = WorkingHoursReportScreenAction.ChangeTo(to = Instant.parse(input = "2020-01-02T02:00:00Z")))
        waitUntil { store.state.shifts.size == 1 }
        assertEquals(expected = "4h 0m", actual = store.state.total)

        store.send(action = WorkingHoursReportScreenAction.ChangeFrom(from = Instant.parse(input = "2020-01-01T23:00:00Z")))
        waitUntil { store.state.total == "3h 0m" }
    }

    /** Verifies that a user picked in the picker and confirmed becomes the user of the report, which shows no shift for a user without time punches. */
    @Test
    fun pickUser() = runUITest {
        val useCases = storedTimePunchesUseCases()
        val other = FakeData.user.copy(uuid = uuid(), name = "Jane Doe")
        useCases.userUseCases.upsertUser(user = other)
        val [store, userPickerStore] = setWorkingHoursReportScreen(useCases = useCases)

        waitUntil { store.state.shifts.size == 2 && userPickerStore.state.items.any { it.user.uuid == other.uuid } }
        onNodeWithTag(testTag = "working_hours_user_pick").performClick()
        waitUntil { userPickerStore.state.open }
        assertEquals(expected = setOf(element = FakeData.adminUser.uuid), actual = userPickerStore.state.picked.toSet())
        onNodeWithTag(testTag = "user_row_${userPickerStore.state.items.indexOfFirst { it.user.uuid == other.uuid }}").performClick()
        waitUntil { userPickerStore.state.picked.toSet() == setOf(element = other.uuid) }
        onNode(matcher = hasTestTag(testTag = "action_save") and hasAnyAncestor(matcher = hasTestTag(testTag = "user_picker"))).performClick()

        waitUntil { !userPickerStore.state.open && store.state.userUuid == other.uuid && store.state.userName == other.name && store.state.shifts.isEmpty() }
        assertEquals(expected = "0h 0m", actual = store.state.total)
        onNodeWithText(text = other.name).assertIsDisplayed()
        onNodeWithTag(testTag = "working_hours_empty").assertIsDisplayed()
    }
}
