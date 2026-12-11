package com.app.builder.ui.navigation.report

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.app.builder.core.config.ClientFlags
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.session.SessionState
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

class ReportListScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(reports = true, timePunches = true) }
    }

    /** Renders the report list screen for the admin user. */
    private fun ComposeUiTest.setReportListScreen() {
        val sessionStore = store { Store<SessionState, Unit>(initialState = SessionState(loaded = true, user = FakeData.adminUser, account = FakeData.adminAccount)) }
        setUI { ReportListScreen(sessionStore = sessionStore) }
    }

    /** Verifies that the report list screen shows the working hours report with its description, and opens it when clicked. */
    @Test
    fun reportListScreen() = runUITest {
        router.navigate(screen = Screen.ReportList, option = Router.NavOption.ADD)
        setReportListScreen()

        onNodeWithTag(testTag = "action_bar").assertIsDisplayed()
        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNodeWithText(text = "report_working_hours").assertIsDisplayed()
        onNodeWithText(text = "report_working_hours_description").assertIsDisplayed()

        onNodeWithTag(testTag = "report_row_0").performClick()
        waitUntil { router.backStack.size == 2 }
        assertEquals(expected = listOf<Screen>(Screen.ReportList, Screen.ReportDetail(report = ReportType.WORKING_HOURS)), actual = router.backStack.toList())
    }

    /** Verifies that the working hours report is not listed while the time punches flag is off. */
    @Test
    fun workingHoursNeedsTheTimePunchesFlag() = runUITest {
        ClientFlags.set { it.copy(timePunches = false) }
        setReportListScreen()

        onNodeWithTag(testTag = "report_list").assertIsDisplayed()
        onNodeWithTag(testTag = "report_row_0").assertDoesNotExist()
    }
}
