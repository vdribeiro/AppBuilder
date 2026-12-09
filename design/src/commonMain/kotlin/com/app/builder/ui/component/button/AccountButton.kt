package com.app.builder.ui.component.button

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.KeyOff
import androidx.compose.material.icons.filled.NoAccounts
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.image.Icon
import com.app.builder.ui.getTranslation

/**
 * An icon button telling the state of a user's login account with one of three icons: a key for an active account, a crossed key for a disabled one and a crossed person when the user has none.
 * The button of an account opens it when clicked. The button of a user without one creates one, and is disabled when one can't be created.
 *
 * @param modifier The [Modifier] to be applied to the button.
 * @param active Whether the account is active, or `null` when the user has none.
 * @param onClick Callback for when the button of an account is clicked, or `null` when the account can't be opened.
 * @param onCreateClick Callback for when the button of a user without an account is clicked, or `null` when one can't be created.
 */
@Composable
fun AccountButton(
    modifier: Modifier = Modifier,
    active: Boolean? = null,
    onClick: (() -> Unit)? = null,
    onCreateClick: (() -> Unit)? = null,
) {
    when (active) {
        true -> Button(
            modifier = modifier.testTag(tag = "user_account"),
            enabled = onClick != null,
            content = { Icon(imageVector = Icons.Filled.Key, contentDescription = getTranslation(key = "user_account_active")) },
            onClick = { onClick?.invoke() },
        )

        false -> Button(
            modifier = modifier.testTag(tag = "user_account"),
            enabled = onClick != null,
            content = { Icon(imageVector = Icons.Filled.KeyOff, contentDescription = getTranslation(key = "user_account_inactive")) },
            onClick = { onClick?.invoke() },
        )

        null -> Button(
            modifier = modifier.testTag(tag = "user_account_create"),
            enabled = onCreateClick != null,
            content = { Icon(imageVector = Icons.Filled.NoAccounts, contentDescription = getTranslation(key = "user_account_none")) },
            onClick = { onCreateClick?.invoke() },
        )
    }
}

@PreviewLightDark
@Composable
private fun AccountButtonPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "user_account_active" to "Active",
            "user_account_inactive" to "Inactive",
            "user_account_none" to "No account",
        )
    )
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        AccountButton(active = true, onClick = {})
        AccountButton(active = false, onClick = {})
        AccountButton(onCreateClick = {})
        AccountButton()
    }
}
