package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.toPersistentMap
import kotlinx.coroutines.Job
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.gateway.push.PushUseCases
import com.app.builder.ui.store.Store

/**
 * Store backing the Notification Preferences Screen, saving each switch change to the current user's notification preferences.
 *
 * @param state The initial [NotificationPreferencesScreenState].
 * @property pushUseCases Use cases used to observe and save the notification preferences of the current user.
 */
class NotificationPreferencesScreenStore(
    state: NotificationPreferencesScreenState,
    private val pushUseCases: PushUseCases,
): Store<NotificationPreferencesScreenState, NotificationPreferencesScreenAction>(initialState = state) {
    init {
        setup()
    }

    override fun reducer(state: NotificationPreferencesScreenState, action: NotificationPreferencesScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is NotificationPreferencesScreenAction.SetShown -> setShown(action = action)
        }
    }

    /**
     * Observes the notification preferences of the current user.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        pushUseCases.observeNotificationPreferences().observe(id = "preferences") { preferences ->
            val shown = preferences.associate { preference -> preference.entityType to preference.shown }.toPersistentMap()
            updateState { it.copy(shown = shown) }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    /**
     * Shows or hides the notifications of an entity type and saves the choice.
     *
     * @param action The action holding the entity type and whether it is shown.
     * @return The [Job] representing this execution.
     */
    private fun setShown(action: NotificationPreferencesScreenAction.SetShown): Job = launch(id = "setShown_${action.entityType}") {
        Telemetry.info(tag = TAG, message = "Set ${action.entityType} notifications shown as ${action.shown}")

        pushUseCases.setNotificationPreference(entityType = action.entityType, shown = action.shown)
    }

    companion object {
        private const val TAG = "NotificationPreferencesScreenStore"
    }
}
