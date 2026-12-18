package com.app.builder.ui.feature.account

import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.toPersistentList
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowDropDown
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Save
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.button.Chip
import com.app.builder.ui.core.button.Dropdown
import com.app.builder.ui.core.button.DropdownItem
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.core.overlay.Dialog
import com.app.builder.ui.core.text.Input
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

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

/**
 * A dropdown of roles with a save and a delete button beside it, and the description of the selected role below.
 * The dropdown shows a custom entry while no role is selected.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param enabled Whether a role can be picked in the dropdown.
 * @param roles An [ImmutableList] of the [RoleItem]s to pick from.
 * @param selected The selected role, or `null` when the permissions match no role.
 * @param onRoleSelected Callback invoked with the role picked in the dropdown.
 * @param onSaveClick Callback invoked when the save button is clicked, or `null` to hide the button.
 * @param onDeleteClick Callback invoked when the delete button is clicked, which is disabled while no role is selected, or `null` to hide the button.
 */
@Composable
fun RoleSelector(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    roles: ImmutableList<RoleItem> = persistentListOf(),
    selected: RoleItem? = null,
    onRoleSelected: (RoleItem) -> Unit = {},
    onSaveClick: (() -> Unit)? = null,
    onDeleteClick: (() -> Unit)? = null,
) {
    val typography = LocalTypography.current

    Column(
        modifier = modifier
            .testTag(tag = "role_selector")
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(space = 4.dp),
    ) {
        Text(
            text = getTranslation(key = "role_title"),
            maxLines = 1,
            marquee = true,
            style = typography.labelMedium
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(space = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(modifier = Modifier.weight(weight = 1f)) {
                var expanded by remember { mutableStateOf(value = false) }
                Chip(
                    modifier = Modifier.testTag(tag = "role_dropdown"),
                    enabled = enabled,
                    text = selected?.name ?: getTranslation(key = "role_custom"),
                    trailingIcon = { Icon(imageVector = Icons.Default.ArrowDropDown) },
                    onClick = { expanded = true }
                )
                Dropdown(
                    expanded = expanded,
                    onDismissRequest = { expanded = false },
                    items = roles.map { role ->
                        DropdownItem(
                            text = role.name,
                            onClick = {
                                expanded = false
                                onRoleSelected(role)
                            }
                        )
                    }.toPersistentList()
                )
            }
            if (onSaveClick != null) Button(
                modifier = Modifier.testTag(tag = "role_save"),
                style = ButtonStyle.TEXT,
                content = { Icon(imageVector = Icons.Default.Save, contentDescription = getTranslation(key = "role_save")) },
                onClick = { onSaveClick() }
            )
            if (onDeleteClick != null) Button(
                modifier = Modifier.testTag(tag = "role_delete"),
                style = ButtonStyle.TEXT,
                enabled = selected != null,
                content = { Icon(imageVector = Icons.Default.Delete, contentDescription = getTranslation(key = "role_delete")) },
                onClick = { onDeleteClick() }
            )
        }
        selected?.description?.takeIf { it.isNotBlank() }?.let {
            Text(
                modifier = Modifier.testTag(tag = "role_description"),
                text = it,
                style = typography.bodyMedium
            )
        }
    }
}

/**
 * A dialog asking for the name and the description a role is saved with.
 * It warns when the name is the one of an existing role, which confirming overwrites, and when another role already holds the same permissions.
 *
 * @param modifier The [Modifier] to be applied to the dialog.
 * @param name The name of the role.
 * @param onNameChange Callback invoked with the edited name.
 * @param description The description of the role.
 * @param onDescriptionChange Callback invoked with the edited description.
 * @param nameTaken Whether an existing role has the [name].
 * @param samePermissions The name of another role that holds the same permissions, or `null` when none does.
 * @param onConfirm Callback invoked when the dialog is confirmed, which a blank [name] disables.
 * @param onDismiss Callback invoked when the dialog is dismissed.
 */
@Composable
fun RoleSaveDialog(
    modifier: Modifier = Modifier,
    name: String = "",
    onNameChange: (String) -> Unit = {},
    description: String = "",
    onDescriptionChange: (String) -> Unit = {},
    nameTaken: Boolean = false,
    samePermissions: String? = null,
    onConfirm: () -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    val typography = LocalTypography.current

    Dialog(
        modifier = modifier.testTag(tag = "role_save_dialog"),
        title = getTranslation(key = "role_save_dialog_title"),
        confirmEnabled = name.isNotBlank(),
        confirmText = getTranslation(key = "role_save_dialog_confirm"),
        dismissText = getTranslation(key = "role_save_dialog_cancel"),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
            Input(
                modifier = Modifier
                    .testTag(tag = "role_name")
                    .fillMaxWidth(),
                label = getTranslation(key = "role_name"),
                value = name,
                onValueChange = onNameChange,
                maxLines = 1,
            )
            Input(
                modifier = Modifier
                    .testTag(tag = "role_description_input")
                    .fillMaxWidth(),
                label = getTranslation(key = "role_description"),
                value = description,
                onValueChange = onDescriptionChange,
                maxLines = 4,
            )
            if (nameTaken) Text(
                modifier = Modifier.testTag(tag = "role_name_taken"),
                text = getTranslation(key = "role_name_taken"),
                style = typography.bodyMedium
            )
            if (samePermissions != null) Text(
                modifier = Modifier.testTag(tag = "role_same_permissions"),
                text = getTranslation(key = "role_same_permissions", args = arrayOf(samePermissions)),
                style = typography.bodyMedium
            )
        }
    }
}

/**
 * A dialog asking to confirm that a role is deleted.
 *
 * @param modifier The [Modifier] to be applied to the dialog.
 * @param name The name of the role.
 * @param onConfirm Callback invoked when the dialog is confirmed.
 * @param onDismiss Callback invoked when the dialog is dismissed.
 */
@Composable
fun RoleDeleteDialog(
    modifier: Modifier = Modifier,
    name: String = "",
    onConfirm: () -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    Dialog(
        modifier = modifier.testTag(tag = "role_delete_dialog"),
        title = getTranslation(key = "role_delete_dialog_title"),
        text = getTranslation(key = "role_delete_dialog_text", args = arrayOf(name)),
        confirmText = getTranslation(key = "role_delete_dialog_confirm"),
        dismissText = getTranslation(key = "role_delete_dialog_cancel"),
        onConfirm = onConfirm,
        onDismiss = onDismiss,
    )
}

@PreviewLightDark
@Composable
private fun RoleSelectorPreview() = Preview {
    InjectTranslations(translations = mapOf("role_title" to "Role", "role_custom" to "Custom"))
    val worker = RoleItem(id = "1", name = "Worker", description = "Reads the buildings and equipment linked to them, and creates their own time punches.")
    Column {
        RoleSelector(roles = persistentListOf(worker), selected = worker)
        RoleSelector(roles = persistentListOf(worker))
        RoleSelector(roles = persistentListOf(worker), selected = worker, enabled = false)
    }
}

@PreviewLightDark
@Composable
private fun RoleSaveDialogPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "role_save_dialog_title" to "Save role",
            "role_save_dialog_confirm" to "Save",
            "role_save_dialog_cancel" to "Cancel",
            "role_name" to "Name",
            "role_description" to "Description",
            "role_name_taken" to "A role with this name exists and will be overwritten.",
            "role_same_permissions" to "The role %1\$s has the same permissions.",
        )
    )
    RoleSaveDialog(name = "Worker", nameTaken = true, samePermissions = "Technician")
}

@PreviewLightDark
@Composable
private fun RoleDeleteDialogPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "role_delete_dialog_title" to "Delete role",
            "role_delete_dialog_text" to "Delete the role %1\$s?",
            "role_delete_dialog_confirm" to "Delete",
            "role_delete_dialog_cancel" to "Cancel",
        )
    )
    RoleDeleteDialog(name = "Worker")
}
