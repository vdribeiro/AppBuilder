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
            settings = entityTypes.map { NotificationSetting(name = it.notificationTranslationKey, shown = state.shown[it] ?: it.notificationShownByDefault) }.toImmutableList(),
            onSettingChange = { name, shown ->
                entityTypes.firstOrNull { it.notificationTranslationKey == name }?.let { store.send(action = NotificationPreferencesScreenAction.SetShown(entityType = it, shown = shown)) }
            },
        )
    }
}

/** The translation key of the entity type's name in the notification preferences. */
private val EntityType.notificationTranslationKey: String
    get() = when (this) {
        EntityType.CLIENT_FLAG -> "notification_client_flag"
        EntityType.CLIENT_CONFIG -> "notification_client_config"
        EntityType.SERVER_FLAG -> "notification_server_flag"
        EntityType.SERVER_CONFIG -> "notification_server_config"
        EntityType.REGISTRY -> "notification_registry"
        EntityType.NOTIFICATION -> "notification_notification"
        EntityType.TRANSLATION -> "notification_translation"
        EntityType.ACCOUNT -> "notification_account"
        EntityType.ROLE -> "notification_role"
        EntityType.USER -> "notification_user"
        EntityType.DEVICE_LOCATION -> "notification_device_location"
        EntityType.REGISTERED_CODE -> "notification_registered_code"
        EntityType.TASK -> "notification_task"
        EntityType.TIME_PUNCH -> "notification_time_punch"
        EntityType.FILE -> "notification_file"
        EntityType.EQUIPMENT -> "notification_equipment"
        EntityType.BUILDING -> "notification_building"
        EntityType.BUILDING_EQUIPMENT -> "notification_building_equipment"
        EntityType.MATERIAL -> "notification_material"
        EntityType.BUILDING_MATERIAL -> "notification_building_material"
        EntityType.BUILDING_USER -> "notification_building_user"
        EntityType.EQUIPMENT_USER -> "notification_equipment_user"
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
