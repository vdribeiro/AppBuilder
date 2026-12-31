package com.app.builder.ui.feature.account

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import androidx.compose.runtime.Immutable

/**
 * Permission item.
 *
 * @property id Identifier of the entity the permission applies to.
 * @property name The translation key of the name of the entity the permission applies to.
 * @property actions The actions an account can be granted on the entity.
 */
@Immutable
data class PermissionItem(
    val id: String = "",
    val name: String = "",
    val actions: ImmutableList<PermissionActionItem> = persistentListOf(),
)
