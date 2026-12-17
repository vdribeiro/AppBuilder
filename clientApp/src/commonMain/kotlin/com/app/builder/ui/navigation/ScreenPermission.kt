package com.app.builder.ui.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.grants
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.container.NoAccess
import com.app.builder.ui.screen.Screen

/** The permission type the account needs [Permission.READ] on to see the screen, or `null` when the screen needs none. */
internal val Screen.permissionType: PermissionType?
    get() = when (this) {
        Screen.Translations -> PermissionType.TRANSLATION
        Screen.DesignComponents, Screen.DesignFeatures, Screen.DesignColors, Screen.DesignShapes, Screen.DesignTypography -> PermissionType.DESIGN
        Screen.Push -> PermissionType.NOTIFICATION
        Screen.Configs -> PermissionType.CONFIG
        Screen.NFC -> PermissionType.NFC
        Screen.TaskList, is Screen.TaskDetail -> PermissionType.TASK
        Screen.EquipmentList, is Screen.EquipmentDetail -> PermissionType.EQUIPMENT
        Screen.BuildingList, is Screen.BuildingDetail -> PermissionType.BUILDING
        Screen.MaterialList, is Screen.MaterialDetail -> PermissionType.MATERIAL
        else -> null
    }

/**
 * Shows the [content] of a screen, or, when the account lacks [Permission.READ] on the screen's [permissionType], a screen telling that it has no access, with a back button.
 * The back button leaves every screen of that [permissionType] below this one too, and opens [authenticatedScreen] when no other screen remains.
 *
 * @param screen The screen to show, or `null` for a key that is no [Screen], which shows the [content].
 * @param account The current user's account, or `null` when none is known, which shows the [content].
 * @param content The content of the screen.
 */
@Composable
internal fun PermissionGate(screen: Screen?, account: Account?, content: @Composable () -> Unit) {
    val permissionType = screen?.permissionType
    if (account == null || permissionType == null || account.permissions.grants(permissionType = permissionType, permission = Permission.READ)) return content()

    val router = LocalRouter.current
    val name = "permission_${permissionType.name.lowercase()}"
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
