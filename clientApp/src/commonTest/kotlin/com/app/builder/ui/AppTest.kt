package com.app.builder.ui

import kotlin.test.Test
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import com.app.builder.Application
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class AppTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** Verifies that, before the application has initialized its dependencies, the app shows the splash screen's logo. */
    @Test
    fun appShowsTheSplashScreenWhileLoading() = runUITest {
        setUI {
            App()
        }

        onNodeWithTag(testTag = "splash_logo").assertIsDisplayed()
        onNodeWithTag(testTag = "action_bar").assertDoesNotExist()
    }

    /** Verifies that, once the application has started, the app leaves the splash screen for the signed out and then the signed in navigation. */
    @Test
    fun appFollowsTheApplicationState() = runUITest {
        Application.appGraph = dependency
        try {
            Application.start()
            Application.dependency.filterNotNull().first()
            setUI {
                App()
            }

            waitUntil { onAllNodesWithTag(testTag = "action_bar").fetchSemanticsNodes().isNotEmpty() }
            onNodeWithTag(testTag = "splash_logo").assertDoesNotExist()

            dependency.get()
                .getUserDependency(account = FakeData.adminAccount)
                .useCases
                .authenticationUseCases
                .login(credentials = FakeData.adminCredentials)
            Application.userDependency.filterNotNull().first()

            waitUntil { onAllNodesWithTag(testTag = "action_bar").fetchSemanticsNodes().isNotEmpty() }
        } finally {
            Application.stop()
        }
    }
}
