package com.app.builder.ui.feature.account

import androidx.compose.runtime.Immutable

/**
 * An action an account can be granted on an entity.
 *
 * @property id Identifier of the action.
 * @property name The translation key of the name of the action.
 * @property mine Whether the checkbox for the account's own rows is checked, or `null` when the action has no such checkbox.
 * @property all Whether the checkbox for every row is checked, or `null` when the action has no such checkbox.
 */
@Immutable
data class PermissionActionItem(
    val id: String = "",
    val name: String = "",
    val mine: Boolean? = null,
    val all: Boolean? = null,
)
