package com.app.builder.ui.feature.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.overlay.Dialog
import com.app.builder.ui.core.text.Input
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * A dialog to type the address of the server the app uses, with a button to fill in the default one, and save and cancel buttons.
 *
 * @param modifier The [Modifier] to be applied to the dialog.
 * @param address The address in the input field.
 * @param onAddressChange Callback invoked with the edited address when the user makes a change.
 * @param checking Whether the address is being checked, which disables everything but the cancel button.
 * @param error The translation key of the reason the address can't be used, or `null` when there is none.
 * @param onDefault Callback for when the default address button is clicked.
 * @param onSave Callback for when the save button is clicked.
 * @param onDismiss Callback for when the dialog is closed without saving.
 */
@Composable
fun ServerDialog(
    modifier: Modifier = Modifier,
    address: String = "",
    onAddressChange: (String) -> Unit = {},
    checking: Boolean = false,
    error: String? = null,
    onDefault: () -> Unit = {},
    onSave: () -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    val typography = LocalTypography.current

    Dialog(
        modifier = modifier.testTag(tag = "server_dialog"),
        title = getTranslation(key = "login_server_title"),
        confirmEnabled = !checking && address.isNotBlank(),
        confirmText = getTranslation(key = "login_server_save"),
        dismissText = getTranslation(key = "login_server_cancel"),
        onConfirm = onSave,
        onDismiss = onDismiss,
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
            Input(
                modifier = Modifier.fillMaxWidth().testTag(tag = "server_address"),
                enabled = !checking,
                value = address,
                onValueChange = onAddressChange,
                maxLines = 1,
                keyboardType = KeyboardType.Uri,
                isError = error != null
            )
            if (error != null) Text(
                modifier = Modifier.testTag(tag = "server_error"),
                text = getTranslation(key = error),
                style = typography.bodyMedium
            )
            Button(
                modifier = Modifier.testTag(tag = "server_default"),
                style = ButtonStyle.TEXT,
                text = getTranslation(key = "login_server_default"),
                enabled = !checking,
                onClick = { onDefault() }
            )
        }
    }
}

@PreviewLightDark
@Composable
private fun ServerDialogPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "login_server_title" to "Server address",
            "login_server_default" to "Use default",
            "login_server_save" to "Save",
            "login_server_cancel" to "Cancel",
            "login_server_unavailable" to "No server answered at this address"
        )
    )
    ServerDialog(
        address = "https://example.com",
        error = "login_server_unavailable"
    )
}
