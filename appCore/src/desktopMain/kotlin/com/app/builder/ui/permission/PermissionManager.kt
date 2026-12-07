package com.app.builder.ui.permission

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import com.app.builder.test.ExcludeFromTesting

/** Desktop [PermissionManager] implementation. Desktop has no runtime permission model, so a permission is granted when desktop supports what it guards. */
@ExcludeFromTesting
private class DesktopPermissionManager: PermissionManager() {
    override suspend fun hasPermission(permission: Permission): Boolean {
        super.hasPermission(permission = permission)
        return permission.supported
    }

    override suspend fun requestPermission(permission: Permission): Boolean {
        super.requestPermission(permission = permission)
        return permission.supported
    }

    /** Whether desktop supports what the permission guards. */
    private val Permission.supported: Boolean
        get() = when (this) {
            Permission.NOTIFICATIONS -> true
            Permission.CAMERA,
            Permission.LOCATION -> false
        }
}

@Composable
actual fun rememberPermissionManager(): PermissionManager = remember { DesktopPermissionManager() }
