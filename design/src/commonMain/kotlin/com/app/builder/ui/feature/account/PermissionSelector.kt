package com.app.builder.ui.feature.account

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toImmutableList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.Section
import com.app.builder.ui.core.button.Checkbox
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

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

/**
 * A list of entities, each in a section that expands and collapses, with one row per action holding a checkbox for the account's own rows and one for every row.
 * Checking the checkbox for every row also checks the one for the account's own rows and disables it.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param enabled Controls the enabled state of the checkboxes. When `false`, user interactions are disabled.
 * @param permissions An [ImmutableList] of [PermissionItem]s, one per entity.
 * @param onPermissionToggled Callback invoked with the edited item when the user makes a change.
 */
@Composable
fun PermissionSelector(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    permissions: ImmutableList<PermissionItem> = persistentListOf(),
    onPermissionToggled: (PermissionItem) -> Unit = {},
) {
    val typography = LocalTypography.current

    Column(modifier = modifier.testTag(tag = "permission_selector")) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                modifier = Modifier.weight(weight = 1f),
                text = getTranslation(key = "permission_title"),
                maxLines = 1,
                marquee = true,
                style = typography.labelMedium
            )
            Text(
                modifier = Modifier.width(width = TOGGLE_WIDTH),
                text = getTranslation(key = "permission_mine"),
                textAlign = TextAlign.Center,
                maxLines = 1,
                marquee = true,
                style = typography.labelMedium
            )
            Text(
                modifier = Modifier.width(width = TOGGLE_WIDTH),
                text = getTranslation(key = "permission_all"),
                textAlign = TextAlign.Center,
                maxLines = 1,
                marquee = true,
                style = typography.labelMedium
            )
        }

        permissions.forEach { permission ->
            Section(label = permission.name) {
                permission.actions.forEach { action ->
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            modifier = Modifier.weight(weight = 1f),
                            text = getTranslation(key = action.name),
                            maxLines = 1,
                            marquee = true,
                            style = typography.bodyMedium
                        )
                        Box(
                            modifier = Modifier.width(width = TOGGLE_WIDTH),
                            contentAlignment = Alignment.Center
                        ) {
                            if (action.mine != null) Checkbox(
                                modifier = Modifier.testTag(tag = "${permission.id}_${action.id}_mine"),
                                enabled = enabled && action.all != true,
                                checked = action.mine,
                                onCheckedChange = { onPermissionToggled(permission.with(action = action.copy(mine = it))) }
                            )
                        }
                        Box(
                            modifier = Modifier.width(width = TOGGLE_WIDTH),
                            contentAlignment = Alignment.Center
                        ) {
                            if (action.all != null) Checkbox(
                                modifier = Modifier.testTag(tag = "${permission.id}_${action.id}_all"),
                                enabled = enabled,
                                checked = action.all,
                                onCheckedChange = { onPermissionToggled(permission.with(action = action.copy(mine = action.mine?.let { mine -> mine || it }, all = it))) }
                            )
                        }
                    }
                }
            }
        }
    }
}

/**
 * Replaces the action of this permission item that has the [PermissionActionItem.id] of [action].
 *
 * @receiver The permission item.
 * @param action The action to put in.
 * @return The permission item with the action replaced.
 */
private fun PermissionItem.with(action: PermissionActionItem): PermissionItem =
    copy(actions = actions.map { if (it.id == action.id) action else it }.toImmutableList())

/** The fixed width of the checkbox columns. */
private val TOGGLE_WIDTH = 64.dp

@PreviewLightDark
@Composable
private fun PermissionSelectorPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "permission_title" to "Permissions",
            "permission_mine" to "Mine",
            "permission_all" to "All",
            "permission_building" to "Buildings",
            "permission_nfc" to "NFC",
            "permission_action_read" to "Read",
            "permission_action_create" to "Create",
            "permission_action_link_user" to "Link users",
            "permission_action_use" to "Use",
        )
    )
    PermissionSelector(
        permissions = persistentListOf(
            PermissionItem(
                id = "BUILDING",
                name = "permission_building",
                actions = persistentListOf(
                    PermissionActionItem(id = "READ", name = "permission_action_read", mine = true, all = true),
                    PermissionActionItem(id = "CREATE", name = "permission_action_create", all = false),
                    PermissionActionItem(id = "LINK_USER", name = "permission_action_link_user", all = false),
                )
            ),
            PermissionItem(
                id = "NFC",
                name = "permission_nfc",
                actions = persistentListOf(PermissionActionItem(id = "USE", name = "permission_action_use", all = true))
            ),
        )
    )
}
