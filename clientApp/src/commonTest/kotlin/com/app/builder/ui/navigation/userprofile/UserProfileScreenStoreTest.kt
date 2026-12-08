package com.app.builder.ui.navigation.userprofile

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import com.app.builder.Application
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class UserProfileScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** Verifies that confirming the reset closes the dialog, signs the user out and starts the application again on its graph. */
    @Test
    fun resetRestartsSignedOut() = runUnitTest {
        Application.appGraph = dependency
        try {
            Application.start()
            assertTrue(actual = Application.await(), message = "the application did not initialize")
            val authenticationUseCases = dependency.get()
                .getUserDependency(account = FakeData.adminAccount)
                .useCases
                .authenticationUseCases
            authenticationUseCases.login(credentials = FakeData.adminCredentials)
            Application.userDependency.filterNotNull().first()
            val store = store {
                UserProfileScreenStore(
                    state = UserProfileScreenState(),
                    authenticationUseCases = authenticationUseCases,
                    translationUseCases = dependency.get().userGraph.useCases.translationUseCases
                )
            }

            store.send(action = UserProfileScreenAction.OpenResetDialog)
            store.stateFlow.first { it.resetDialogOpen }
            store.send(action = UserProfileScreenAction.Reset)
            Application.state.first { it == Application.State.UNAUTHENTICATED }

            assertFalse(actual = store.state.resetDialogOpen)
            assertSame(expected = dependency.get(), actual = Application.dependency.value)
            assertNull(actual = Application.userDependency.value)
        } finally {
            Application.stop()
        }
    }
}
