package com.app.builder.ui.navigation.userprofile

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.collections.immutable.persistentMapOf
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.EntityType
import com.app.builder.domain.gateway.notificationpreference.NotificationPreferenceUseCases
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class NotificationPreferencesScreenTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(tasks = true, buildings = true) }
    }

    /** Gets the notification preference use cases of the admin. */
    private suspend fun adminUseCases(): NotificationPreferenceUseCases =
        dependency.get().getUserDependency(account = FakeData.adminAccount).useCases.notificationPreferenceUseCases

    /** Verifies that showing an entity type's notifications saves the choice for the user. */
    @Test
    fun setShownSavesTheChoice() = runUnitTest {
        val store = store { NotificationPreferencesScreenStore(state = NotificationPreferencesScreenState(), notificationPreferenceUseCases = adminUseCases()) }

        store.send(action = NotificationPreferencesScreenAction.SetShown(entityType = EntityType.TASK, shown = true))
        store.stateFlow.first { it.shown == persistentMapOf(EntityType.TASK to true) }
    }

    /** Verifies that the guest saves no notification preference. */
    @Test
    fun guestSavesNoChoice() = runUnitTest {
        val useCases = dependency.get().userGraph.useCases.notificationPreferenceUseCases

        useCases.setNotificationPreference(entityType = EntityType.TASK, shown = true)

        assertEquals(expected = emptyList(), actual = useCases.observeNotificationPreferences().first())
    }

    /** Verifies that only the entity types whose client feature flag is on get a row, accounts always, that each switch starts at the default of its entity type, and that a switch saves its type. */
    @Test
    fun notificationPreferencesScreen() = runUITest {
        val store = store { NotificationPreferencesScreenStore(state = NotificationPreferencesScreenState(), notificationPreferenceUseCases = adminUseCases()) }

        setUI { NotificationPreferencesScreen(store = store) }

        onNodeWithTag(testTag = "notification_account_switch").assertIsOn()
        onNodeWithTag(testTag = "notification_building_switch").assertIsOff()
        onNodeWithTag(testTag = "notification_task_switch").assertIsOff().performClick()
        onNodeWithTag(testTag = "notification_material").assertDoesNotExist()

        waitUntil { store.state.shown == persistentMapOf(EntityType.TASK to true) }
        onNodeWithTag(testTag = "notification_task_switch").assertIsOn()
    }
}
