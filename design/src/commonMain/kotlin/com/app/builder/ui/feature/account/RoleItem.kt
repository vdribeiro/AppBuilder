package com.app.builder.ui.feature.account

import androidx.compose.runtime.Immutable

/**
 * A role: a named set of permissions.
 *
 * @property id Identifier of the role.
 * @property name The name of the role, as it was saved.
 * @property description What the role is for, as it was saved, or empty when it has none.
 */
@Immutable
data class RoleItem(
    val id: String = "",
    val name: String = "",
    val description: String = "",
)
