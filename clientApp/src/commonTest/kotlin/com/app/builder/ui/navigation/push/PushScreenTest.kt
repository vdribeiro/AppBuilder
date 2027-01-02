package com.app.builder.ui.navigation.push

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isSelected
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.feature.account.SessionStore
import com.app.builder.ui.feature.push.PushPayloadType

class PushScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** Verifies sending push notifications as a broadcast, to a selected user, and for the sync and reset payload types, the reset one after its confirmation dialog. */
    @Test
    fun pushScreen() = runUITest {
        ClientFlags.set { it.copy(notifications = true) }
        val authenticatedUseCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        authenticatedUseCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)

        val pushScreenStore = store {
            PushScreenStore(
                state = PushScreenState(),
                pushUseCases = authenticatedUseCases.pushUseCases,
                userUseCases = authenticatedUseCases.userUseCases,
                authenticationUseCases = authenticatedUseCases.authenticationUseCases
            )
        }

        val sessionStore = store { SessionStore(state = SessionState(), authenticationUseCases = authenticatedUseCases.authenticationUseCases) }

        setUI { PushScreen(sessionStore = sessionStore, store = pushScreenStore) }

        onNodeWithTag(testTag = "navigation_bar").assertIsDisplayed()
        onNode(matcher = isSelected() and hasText(text = "navigation_push")).assertIsDisplayed()
        onNodeWithText(text = "push_field_type").assertIsDisplayed()
        onNodeWithText(text = "push_field_broadcast").assertIsDisplayed()
        onNodeWithText(text = "push_type_notification_description").assertIsDisplayed()
        onNodeWithText(text = "push_field_title").assertIsDisplayed()
        onNodeWithText(text = "push_field_description").assertIsDisplayed()
        onNodeWithText(text = "push_send").assertIsDisplayed()
        assertEquals(expected = listOf(FakeData.adminUser.name), actual = pushScreenStore.state.users.map { it.user.name })
        assertFalse(actual = pushScreenStore.state.broadcast)
        onNodeWithText(text = "push_users").assertIsDisplayed()

        pushScreenStore.send(action = PushScreenAction.ToggleBroadcast(value = true))
        pushScreenStore.send(action = PushScreenAction.UpdateTitle(value = "Title"))
        pushScreenStore.send(action = PushScreenAction.UpdateDescription(value = "Description"))
        pushScreenStore.send(action = PushScreenAction.Send)
        waitUntil { pushScreenStore.state.sent != null }

        onNodeWithText(text = "push_sent").assertIsDisplayed()
        assertFalse(actual = pushScreenStore.state.sending)
        assertEquals(expected = 1, actual = pushScreenStore.state.sent)

        pushScreenStore.send(action = PushScreenAction.ToggleBroadcast(value = false))
        waitForIdle()

        onNodeWithText(text = "push_users").assertIsDisplayed()
        val user = pushScreenStore.state.users.first()
        pushScreenStore.send(action = PushScreenAction.ToggleUser(user = user))
        waitForIdle()
        assertEquals(expected = listOf(user), actual = pushScreenStore.state.selectedUsers)

        pushScreenStore.send(action = PushScreenAction.Send)
        waitUntil { pushScreenStore.state.sent != null }
        assertEquals(expected = 1, actual = pushScreenStore.state.sent)

        pushScreenStore.send(action = PushScreenAction.SelectType(type = PushPayloadType.SYNC))
        pushScreenStore.send(action = PushScreenAction.ToggleBroadcast(value = true))
        waitForIdle()
        onNodeWithText(text = "push_type_sync_description").assertIsDisplayed()
        pushScreenStore.send(action = PushScreenAction.Send)
        waitUntil { pushScreenStore.state.sent != null }
        assertEquals(expected = 1, actual = pushScreenStore.state.sent)

        pushScreenStore.send(action = PushScreenAction.SelectType(type = PushPayloadType.RESET))
        waitForIdle()
        onNodeWithText(text = "push_type_reset_description").assertIsDisplayed()
        pushScreenStore.send(action = PushScreenAction.Send)
        waitForIdle()
        onNodeWithTag(testTag = "push_reset_dialog").assertIsDisplayed()
        assertNull(actual = pushScreenStore.state.sent)

        pushScreenStore.send(action = PushScreenAction.DismissReset)
        waitForIdle()
        onNodeWithTag(testTag = "push_reset_dialog").assertDoesNotExist()
        assertNull(actual = pushScreenStore.state.sent)

        pushScreenStore.send(action = PushScreenAction.Send)
        pushScreenStore.send(action = PushScreenAction.ConfirmReset)
        waitUntil { pushScreenStore.state.sent != null }
        onNodeWithTag(testTag = "push_reset_dialog").assertDoesNotExist()
        assertEquals(expected = 1, actual = pushScreenStore.state.sent)
    }
}
