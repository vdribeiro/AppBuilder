package com.app.builder.ui.navigation.userprofile

import kotlinx.collections.immutable.persistentMapOf
import kotlinx.collections.immutable.toImmutableList
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.EntityType
import com.app.builder.domain.notification.notificationShownByDefault
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.feature.user.NotificationSetting
import com.app.builder.ui.feature.user.NotificationSettings
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Notification Preferences Screen: a switch per entity type that sends notifications and whose client feature flag is on, set to the default of the entity type until the user changes it.
 *
 * @param store Provides the notification preferences screen state and receives its actions.
 */
@Composable
fun NotificationPreferencesScreen(store: Store<NotificationPreferencesScreenState, NotificationPreferencesScreenAction>) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()

    val router = LocalRouter.current
    val entityTypes = notificationEntityTypes.filter { it.available(flags = flags) }

    Screen(
        onBackClick = { router.back() },
        topBar = {
            TopActionBar(
                title = "notification_settings_title",
                onBackClick = { router.back() }
            )
        },
    ) {
        NotificationSettings(
            settings = entityTypes.map { NotificationSetting(name = it.notificationKey, shown = state.shown[it] ?: it.notificationShownByDefault) }.toImmutableList(),
            onSettingChange = { name, shown ->
                entityTypes.firstOrNull { it.notificationKey == name }?.let { store.send(action = NotificationPreferencesScreenAction.SetShown(entityType = it, shown = shown)) }
            },
        )
    }
}

@PreviewLightDark
@Composable
private fun NotificationPreferencesScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "notification_settings_title" to "Notifications",
            "notification_settings_types" to "Show notifications for",
            "notification_account" to "Account",
        )
    )
    NotificationPreferencesScreen(
        store = previewStore(initialState = NotificationPreferencesScreenState(shown = persistentMapOf(EntityType.TASK to true)))
    )
}
