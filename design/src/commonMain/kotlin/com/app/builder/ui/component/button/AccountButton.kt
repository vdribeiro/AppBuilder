package com.app.builder.ui.component.button

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ManageAccounts
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.getTranslation

/**
 * An icon button that opens the login account of a user.
 *
 * @param modifier The [Modifier] to be applied to the button.
 * @param onClick Callback for when the button is clicked.
 */
@Composable
fun AccountButton(
    modifier: Modifier = Modifier,
    onClick: () -> Unit = {},
) {
    Button(
        modifier = modifier.testTag(tag = "action_account"),
        content = { Icon(imageVector = Icons.Filled.ManageAccounts, contentDescription = getTranslation(key = "user_account")) },
        onClick = { onClick() },
    )
}

@PreviewLightDark
@Composable
private fun AccountButtonPreview() = Preview {
    InjectTranslations(translations = mapOf("user_account" to "Account"))
    AccountButton()
}
