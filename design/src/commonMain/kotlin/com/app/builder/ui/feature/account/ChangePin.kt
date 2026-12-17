package com.app.builder.ui.feature.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.LocalTypography
import com.app.builder.ui.Preview
import com.app.builder.ui.component.field.TextField
import com.app.builder.ui.core.button.Button
import com.app.builder.ui.core.button.ButtonStyle
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * A change PIN form of PINs that can be shown, below a text telling whether the account has a PIN.
 * The change is proven with the password of the account, or with its current PIN when [currentPin] is given, or with nothing when [password] is `null` too.
 * The submit button is enabled once the proof is filled, the PIN has [pinLength] digits and its confirmation matches it.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param loading Whether the PIN change is currently loading.
 * @param pinSet Whether the account has a PIN, which changes the text above the form.
 * @param password The password of the account, or `null` to hide it.
 * @param onPasswordValueChange Callback invoked with the edited password when the user makes a change.
 * @param currentPin The current PIN of the account, or `null` to hide it.
 * @param onCurrentPinValueChange Callback invoked with the edited current PIN when the user makes a change.
 * @param pin The new PIN.
 * @param onPinValueChange Callback invoked with the edited PIN when the user makes a change.
 * @param confirmPin The confirmation of the new PIN, in an error state while it is filled and differs from [pin].
 * @param onConfirmPinValueChange Callback invoked with the edited confirmation when the user makes a change.
 * @param pinLength The number of digits of a PIN.
 * @param onSubmit Callback invoked when the user submits the form.
 * @param onRemove Callback invoked when the user removes the PIN, which only takes the proof, or `null` to hide the remove button.
 */
@Composable
fun ChangePin(
    modifier: Modifier = Modifier,
    loading: Boolean = false,
    pinSet: Boolean = false,
    password: String? = "",
    onPasswordValueChange: (String) -> Unit = {},
    currentPin: String? = null,
    onCurrentPinValueChange: (String) -> Unit = {},
    pin: String = "",
    onPinValueChange: (String) -> Unit = {},
    confirmPin: String = "",
    onConfirmPinValueChange: (String) -> Unit = {},
    pinLength: Int = 6,
    onSubmit: () -> Unit = {},
    onRemove: (() -> Unit)? = null,
) {
    val proven = password?.isNotBlank() != false && currentPin?.let { it.length == pinLength } != false

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 16.dp)
    ) {
        Text(
            modifier = Modifier
                .testTag(tag = "pin_status")
                .padding(horizontal = 16.dp),
            text = getTranslation(key = if (pinSet) "change_pin_set" else "change_pin_none"),
            style = LocalTypography.current.bodyMedium
        )

        if (password != null) TextField(
            modifier = Modifier.testTag(tag = "password"),
            value = password,
            editing = true,
            keyboardType = KeyboardType.Password,
            onValueChange = onPasswordValueChange,
            label = "change_pin_password",
            enabled = !loading,
        )

        if (currentPin != null) TextField(
            modifier = Modifier.testTag(tag = "current_pin"),
            value = currentPin,
            editing = true,
            keyboardType = KeyboardType.NumberPassword,
            onValueChange = onCurrentPinValueChange,
            label = "change_pin_current",
            enabled = !loading,
        )

        TextField(
            modifier = Modifier.testTag(tag = "new_pin"),
            value = pin,
            editing = true,
            keyboardType = KeyboardType.NumberPassword,
            onValueChange = onPinValueChange,
            label = "change_pin_new",
            enabled = !loading,
        )

        TextField(
            modifier = Modifier.testTag(tag = "confirm_pin"),
            value = confirmPin,
            editing = true,
            keyboardType = KeyboardType.NumberPassword,
            onValueChange = onConfirmPinValueChange,
            label = "change_pin_confirm",
            enabled = !loading,
            isError = confirmPin.isNotEmpty() && confirmPin != pin,
        )

        Spacer(modifier = Modifier.height(height = 16.dp))

        Button(
            modifier = Modifier
                .testTag(tag = "change_pin")
                .fillMaxWidth()
                .padding(horizontal = 16.dp),
            text = getTranslation(key = "change_pin_submit"),
            loading = loading,
            enabled = !loading && proven && pin.length == pinLength && confirmPin == pin,
            onClick = { onSubmit() }
        )

        if (onRemove != null) Button(
            modifier = Modifier.testTag(tag = "remove_pin"),
            style = ButtonStyle.TEXT,
            text = getTranslation(key = "change_pin_remove"),
            enabled = !loading && proven,
            onClick = { onRemove() }
        )
    }
}

@PreviewLightDark
@Composable
private fun ChangePinPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "change_pin_set" to "Your tag asks for this PIN when you log in with it.",
            "change_pin_password" to "Password",
            "change_pin_new" to "New PIN",
            "change_pin_confirm" to "Confirm PIN",
            "change_pin_submit" to "Submit",
            "change_pin_remove" to "Remove PIN"
        )
    )
    ChangePin(
        pinSet = true,
        password = "password123",
        pin = "123456",
        confirmPin = "12345",
        onRemove = {}
    )
}
