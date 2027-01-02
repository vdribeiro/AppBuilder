package com.app.builder.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.shows
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.container.NoAccess
import com.app.builder.ui.screen.Screen

/** The permission type the account must be able to see to open the screen (checked with [shows]), or `null` when the screen needs none. */
internal val Screen.permissionType: PermissionType?
    get() = when (this) {
        Screen.Translations -> PermissionType.TRANSLATION
        Screen.DesignComponents, Screen.DesignFeatures, Screen.DesignColors, Screen.DesignShapes, Screen.DesignTypography -> PermissionType.DESIGN
        Screen.DeviceFiles -> PermissionType.DEVICE_FILE
        Screen.Push -> PermissionType.PUSH
        Screen.Configs -> PermissionType.CONFIG
        Screen.NFC -> PermissionType.NFC
        Screen.TaskList, is Screen.TaskDetail -> PermissionType.TASK
        Screen.FileList, is Screen.FileDetail -> PermissionType.FILE
        Screen.EquipmentList, is Screen.EquipmentDetail -> PermissionType.EQUIPMENT
        Screen.BuildingList, is Screen.BuildingDetail -> PermissionType.BUILDING
        Screen.MaterialList, is Screen.MaterialDetail -> PermissionType.MATERIAL
        Screen.TimePunchList, is Screen.TimePunchDetail -> PermissionType.TIME_PUNCH
        Screen.DeviceLocationList, is Screen.DeviceLocationDetail -> PermissionType.DEVICE_LOCATION
        Screen.RegistryList, is Screen.RegistryDetail, Screen.RegistryReport -> PermissionType.REGISTRY
        else -> null
    }

/**
 * Shows the [content] of a screen. When the account cannot see the screen's [permissionType], a no access screen with a back button is shown in its place.
 * The back button leaves every screen of that [permissionType] below this one too, and opens [authenticatedScreen] when no other screen remains.
 *
 * @param screen The screen to show, or `null` for a key that is no [Screen], which shows the [content].
 * @param account The current user's account, or `null` when none is known, which shows the [content].
 * @param content The content of the screen.
 */
@Composable
internal fun PermissionGate(screen: Screen?, account: Account?, content: @Composable () -> Unit) {
    val permissionType = screen?.permissionType
    if (account == null || permissionType == null || account.permissions.shows(permissionType = permissionType)) return content()

    val router = LocalRouter.current
    val name = permissionType.translationKey
    val onBack: () -> Unit = {
        while (router.backStack.size > 1 && (router.backStack[router.backStack.size - 2] as? Screen)?.permissionType == permissionType) router.back()
        router.back(fallback = authenticatedScreen)
    }
    Screen(
        onBackClick = onBack,
        contentAlignment = Alignment.Center,
        topBar = {
            TopActionBar(
                title = name,
                onBackClick = onBack
            )
        }
    ) {
        NoAccess(name = name)
    }
}

/** The translation key of the permission type's label. */
internal val PermissionType.translationKey: String
    get() = when (this) {
        PermissionType.CONFIG -> "permission_config"
        PermissionType.DESIGN -> "permission_design"
        PermissionType.DEVICE_FILE -> "permission_device_file"
        PermissionType.REGISTRY -> "permission_registry"
        PermissionType.PUSH -> "permission_push"
        PermissionType.TRANSLATION -> "permission_translation"
        PermissionType.ACCOUNT -> "permission_account"
        PermissionType.USER -> "permission_user"
        PermissionType.DEVICE_LOCATION -> "permission_device_location"
        PermissionType.NFC -> "permission_nfc"
        PermissionType.TASK -> "permission_task"
        PermissionType.TIME_PUNCH -> "permission_time_punch"
        PermissionType.FILE -> "permission_file"
        PermissionType.EQUIPMENT -> "permission_equipment"
        PermissionType.BUILDING -> "permission_building"
        PermissionType.MATERIAL -> "permission_material"
    }
