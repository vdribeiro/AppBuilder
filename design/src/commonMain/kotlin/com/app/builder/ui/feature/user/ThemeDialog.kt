package com.app.builder.ui.feature.user

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.data.theme.ThemeMode
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.RadioButton
import com.app.builder.ui.core.overlay.Dialog
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * A dialog to pick the color scheme the app displays, listing the theme modes as radio options, with apply and cancel buttons.
 *
 * @param modifier The [Modifier] to be applied to the dialog.
 * @param selectedMode The ticked theme mode.
 * @param onModeSelected Callback invoked with the theme mode clicked.
 * @param onApply Callback for when the apply button is clicked.
 * @param onDismiss Callback for when the dialog is closed without applying.
 */
@Composable
fun ThemeDialog(
    modifier: Modifier = Modifier,
    selectedMode: ThemeMode = ThemeMode.SYSTEM,
    onModeSelected: (ThemeMode) -> Unit = {},
    onApply: () -> Unit = {},
    onDismiss: () -> Unit = {},
) {
    val typography = LocalTypography.current

    Dialog(
        modifier = modifier.testTag(tag = "theme_dialog"),
        title = getTranslation(key = "theme_dialog_title"),
        confirmText = getTranslation(key = "theme_dialog_apply"),
        dismissText = getTranslation(key = "theme_dialog_cancel"),
        onConfirm = onApply,
        onDismiss = onDismiss,
    ) {
        Column(modifier = Modifier.verticalScroll(state = rememberScrollState())) {
            ThemeMode.entries.forEach { candidate ->
                Row(
                    modifier = Modifier
                        .testTag(tag = "theme_${candidate.name.lowercase()}")
                        .fillMaxWidth()
                        .selectable(
                            selected = candidate == selectedMode,
                            role = Role.RadioButton,
                            onClick = { onModeSelected(candidate) }
                        )
                        .padding(vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(space = 16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    RadioButton(selected = candidate == selectedMode)
                    Text(text = getTranslation(key = candidate.dialogTranslationKey), maxLines = 1, style = typography.bodyLarge)
                }
            }
        }
    }
}

/** The translation key of the mode's label in the theme dialog. */
private val ThemeMode.dialogTranslationKey: String
    get() = when (this) {
        ThemeMode.SYSTEM -> "theme_dialog_system"
        ThemeMode.LIGHT -> "theme_dialog_light"
        ThemeMode.DARK -> "theme_dialog_dark"
    }

@PreviewLightDark
@Composable
private fun ThemeDialogPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "theme_dialog_title" to "Theme",
            "theme_dialog_system" to "System",
            "theme_dialog_light" to "Light",
            "theme_dialog_dark" to "Dark",
            "theme_dialog_apply" to "Apply",
            "theme_dialog_cancel" to "Cancel"
        )
    )
    ThemeDialog(selectedMode = ThemeMode.DARK)
}
