package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.toPersistentSet
import kotlinx.coroutines.Job
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.storage.AppFile
import com.app.builder.ui.store.Store

/**
 * Store backing the Notification Preferences Screen, saving each switch change to the current user's notification preferences on this device.
 *
 * @param state The initial [NotificationPreferencesScreenState].
 */
class NotificationPreferencesScreenStore(
    state: NotificationPreferencesScreenState,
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
     * Observes the entity types whose notifications the current user hid.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        AppFile.NotificationPreferences.hidden().observe(id = "hidden") { hidden ->
            updateState { it.copy(hidden = hidden.toPersistentSet()) }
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

        if (!AppFile.NotificationPreferences.set(entityType = action.entityType, shown = action.shown)) {
            Telemetry.error(tag = TAG, message = "Unable to save ${action.entityType} notifications shown as ${action.shown}")
        }
    }

    companion object {
        private const val TAG = "NotificationPreferencesScreenStore"
    }
}
