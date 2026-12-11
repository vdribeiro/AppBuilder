package com.app.builder.ui.navigation.userprofile

import kotlin.test.Test
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.app.builder.core.config.ClientFlags
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.EntityType
import com.app.builder.test.TestCase

class NotificationPreferencesScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(tasks = true, buildings = true) }
    }

    /** Verifies that hiding and showing an entity type's notifications saves the choice for the current user. */
    @Test
    fun setShownSavesTheChoice() = runUnitTest {
        val store = store { NotificationPreferencesScreenStore(state = NotificationPreferencesScreenState()) }

        store.send(action = NotificationPreferencesScreenAction.SetShown(entityType = EntityType.TASK, shown = false))
        AppFile.NotificationPreferences.hidden().first { it == setOf(EntityType.TASK) }
        store.stateFlow.first { it.hidden == setOf(EntityType.TASK) }

        store.send(action = NotificationPreferencesScreenAction.SetShown(entityType = EntityType.TASK, shown = true))
        AppFile.NotificationPreferences.hidden().first { it.isEmpty() }
        store.stateFlow.first { it.hidden.isEmpty() }
    }

    /** Verifies that only the entity types whose client feature flag is on get a row, accounts always, and that a switch hides its type. */
    @Test
    fun notificationPreferencesScreen() = runUITest {
        val store = store { NotificationPreferencesScreenStore(state = NotificationPreferencesScreenState()) }

        setUI { NotificationPreferencesScreen(store = store) }

        onNodeWithTag(testTag = "notification_account_switch").assertIsOn()
        onNodeWithTag(testTag = "notification_building_switch").assertIsOn()
        onNodeWithTag(testTag = "notification_task_switch").assertIsOn().performClick()
        onNodeWithTag(testTag = "notification_material").assertDoesNotExist()

        waitUntil { store.state.hidden == setOf(EntityType.TASK) }
        onNodeWithTag(testTag = "notification_task_switch").assertIsOff()
    }
}
