package com.app.builder.ui.feature.account

import kotlin.time.Duration.Companion.seconds
import kotlin.time.TimeMark
import kotlin.time.TimeSource
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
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
import com.app.builder.ui.core.text.Input
import com.app.builder.ui.core.text.Text
import com.app.builder.ui.getTranslation

/**
 * A login form. While [passwordChangeRequired], it also asks for a new password and its confirmation, and the submit button sets the new password.
 * While [pinRequired], it only asks for the PIN of a tag, with a button to go back to the username and password.
 *
 * @param modifier The [Modifier] to be applied to the root layout.
 * @param loading Whether the login is currently loading.
 * @param username The current username.
 * @param onUsernameValueChange Callback invoked with the edited username when the user makes a change.
 * @param password The current password.
 * @param onPasswordValueChange Callback invoked with the edited password when the user makes a change.
 * @param passwordChangeRequired Whether the password is a temporary one that has to be replaced, which shows the new password fields.
 * @param newPassword The new password.
 * @param onNewPasswordValueChange Callback invoked with the edited new password when the user makes a change.
 * @param confirmPassword The confirmation of the new password, in an error state while it is filled and differs from [newPassword].
 * @param onConfirmPasswordValueChange Callback invoked with the edited confirmation when the user makes a change.
 * @param pinRequired Whether the login is one with a tag that needs its PIN, which replaces the username and passwords with the PIN field.
 * @param pin The PIN.
 * @param pinLength The number of digits of a PIN, which the submit button waits for.
 * @param onPinValueChange Callback invoked with the edited PIN when the user makes a change.
 * @param onPinCancel Callback invoked when the user goes back to the username and password.
 * @param onSubmit Callback invoked when the user submits the form.
 * @param onAppNameTaps Callback invoked when the user taps the app name [APP_NAME_TAPS] times in a row.
 */
@Composable
fun Login(
    modifier: Modifier = Modifier,
    loading: Boolean = true,
    username: String = "",
    onUsernameValueChange: (String) -> Unit = {},
    password: String = "",
    onPasswordValueChange: (String) -> Unit = {},
    passwordChangeRequired: Boolean = false,
    newPassword: String = "",
    onNewPasswordValueChange: (String) -> Unit = {},
    confirmPassword: String = "",
    onConfirmPasswordValueChange: (String) -> Unit = {},
    pinRequired: Boolean = false,
    pin: String = "",
    pinLength: Int = 6,
    onPinValueChange: (String) -> Unit = {},
    onPinCancel: () -> Unit = {},
    onSubmit: () -> Unit = {},
    onAppNameTaps: () -> Unit = {},
) {
    val typography = LocalTypography.current
    val focusRequester = remember { FocusRequester() }

    LaunchedEffect(key1 = pinRequired) {
        if (!loading) focusRequester.requestFocus()
    }

    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(space = 16.dp)
    ) {
        Text(
            modifier = Modifier
                .testTag(tag = "app_name")
                .onTaps(count = APP_NAME_TAPS, onTaps = onAppNameTaps),
            text = getTranslation(key = "login_app_name"),
            style = typography.headlineMedium
        )

        Spacer(modifier = Modifier.height(height = 32.dp))

        if (pinRequired) {
            Text(
                modifier = Modifier
                    .testTag(tag = "pin_required")
                    .padding(horizontal = 16.dp),
                text = getTranslation(key = "login_pin_required"),
                style = typography.bodyMedium
            )
            TextField(
                modifier = Modifier
                    .testTag(tag = "pin")
                    .focusRequester(focusRequester = focusRequester),
                value = pin,
                editing = true,
                keyboardType = KeyboardType.NumberPassword,
                enabled = !loading,
                onValueChange = onPinValueChange,
                label = "login_pin",
            )

            Spacer(modifier = Modifier.height(height = 16.dp))

            Button(
                modifier = Modifier
                    .testTag(tag = "login")
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                text = getTranslation(key = "login_submit"),
                loading = loading,
                enabled = !loading && pin.length == pinLength,
                onClick = { onSubmit() }
            )
            Button(
                modifier = Modifier.testTag(tag = "pin_cancel"),
                style = ButtonStyle.TEXT,
                text = getTranslation(key = "login_use_password"),
                enabled = !loading,
                onClick = { onPinCancel() }
            )
        } else {
            // Username Input
            Column(
                modifier = Modifier.padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(space = 4.dp)
            ) {
                Text(text = getTranslation(key = "login_username"), style = typography.labelMedium)
                Input(
                    modifier = Modifier
                        .testTag(tag = "username")
                        .focusRequester(focusRequester = focusRequester)
                        .fillMaxWidth(),
                    value = username,
                    onValueChange = onUsernameValueChange,
                    enabled = !loading,
                    maxLines = 1,
                )
            }

            // Password Input
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    modifier = Modifier.padding(horizontal = 16.dp),
                    text = getTranslation(key = if (passwordChangeRequired) "login_temporary_password" else "login_password"),
                    style = typography.labelMedium
                )
                TextField(
                    modifier = Modifier.testTag(tag = "password"),
                    value = password,
                    editing = true,
                    keyboardType = KeyboardType.Password,
                    enabled = !loading,
                    onValueChange = onPasswordValueChange,
                )
            }

            if (passwordChangeRequired) {
                Text(
                    modifier = Modifier
                        .testTag(tag = "password_change_required")
                        .padding(horizontal = 16.dp),
                    text = getTranslation(key = "login_password_change_required"),
                    style = typography.bodyMedium
                )
                TextField(
                    modifier = Modifier.testTag(tag = "new_password"),
                    value = newPassword,
                    editing = true,
                    keyboardType = KeyboardType.Password,
                    enabled = !loading,
                    onValueChange = onNewPasswordValueChange,
                    label = "change_password_new",
                )
                TextField(
                    modifier = Modifier.testTag(tag = "confirm_password"),
                    value = confirmPassword,
                    editing = true,
                    keyboardType = KeyboardType.Password,
                    enabled = !loading,
                    onValueChange = onConfirmPasswordValueChange,
                    label = "change_password_confirm",
                    isError = confirmPassword.isNotEmpty() && confirmPassword != newPassword,
                )
            }

            Spacer(modifier = Modifier.height(height = 16.dp))

            // Submit Button
            Button(
                modifier = Modifier
                    .testTag(tag = "login")
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                text = getTranslation(key = if (passwordChangeRequired) "login_set_password" else "login_submit"),
                loading = loading,
                enabled = !loading && username.isNotBlank() && password.isNotBlank() && (!passwordChangeRequired || (newPassword.isNotBlank() && confirmPassword == newPassword)),
                onClick = { onSubmit() }
            )
        }
    }
}

/** The number of taps on the app name that invoke its callback. */
private const val APP_NAME_TAPS = 5

/** The longest pause between two taps in a row. */
private val tapTimeout = 2.seconds

/**
 * Listens for taps in a row, with no more than [tapTimeout] between them.
 *
 * @param count The number of taps.
 * @param onTaps Callback invoked at the last tap, after which the count starts again.
 * @return The modified [Modifier].
 */
@Composable
private fun Modifier.onTaps(count: Int, onTaps: () -> Unit): Modifier {
    val currentOnTaps by rememberUpdatedState(newValue = onTaps)
    return pointerInput(key1 = count) {
        var taps = 0
        var lastTap: TimeMark? = null
        detectTapGestures {
            val inRow = lastTap?.let { mark -> mark.elapsedNow() <= tapTimeout } ?: false
            taps = if (inRow) taps + 1 else 1
            lastTap = TimeSource.Monotonic.markNow()
            if (taps == count) {
                taps = 0
                currentOnTaps()
            }
        }
    }
}

@PreviewLightDark
@Composable
private fun LoginPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "login_app_name" to "App Builder",
            "login_username" to "Username",
            "login_password" to "Password",
            "login_submit" to "Login"
        )
    )
    Login(
        loading = true,
        username = "test@example.com",
        password = "password123"
    )
}

@PreviewLightDark
@Composable
private fun LoginPinRequiredPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "login_app_name" to "App Builder",
            "login_pin_required" to "Enter the PIN of your tag to log in.",
            "login_pin" to "PIN",
            "login_submit" to "Login",
            "login_use_password" to "Log in with password"
        )
    )
    Login(
        loading = false,
        pinRequired = true,
        pin = "1234"
    )
}

@PreviewLightDark
@Composable
private fun LoginPasswordChangeRequiredPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "login_app_name" to "App Builder",
            "login_username" to "Username",
            "login_temporary_password" to "Temporary password",
            "login_password_change_required" to "Your password was reset. Choose a new password to log in.",
            "change_password_new" to "New Password",
            "change_password_confirm" to "Confirm Password",
            "login_set_password" to "Set password and log in"
        )
    )
    Login(
        loading = false,
        username = "jane",
        password = "Kx7mPq2RtV9a",
        passwordChangeRequired = true,
        newPassword = "a new password",
        confirmPassword = "a new passw"
    )
}
