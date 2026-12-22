package com.app.builder.ui.core.text

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.text.input.rememberTextFieldState
import androidx.compose.foundation.text.input.setTextAndPlaceCursorAtEnd
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.compose.ui.unit.dp
import com.app.builder.ui.Preview
import com.app.builder.ui.core.image.Icon

/**
 * Text entry component that standardizes the visual representation of input fields across the user interface, supporting fully customizable styling configurations,
 * maximum horizontal line layouts, and slot-based auxiliary decorations like leading search or filter icons.
 *
 * @param modifier The [Modifier] to be applied to the bounding layout structure of the text input.
 * @param enabled Controls whether the input can accept user focus, selection gestures, or keystroke input updates.
 * @param value The text buffer string value currently displayed inside the layout window.
 * @param onValueChange Callback dispatched instantly on every localized keyboard input stroke update.
 * @param label An optional label shown inside the field and floating above the value once it has focus or content.
 * @param maxLines The maximum number of lines before the input scrolls vertically. With `1`, the input is single line: it scrolls horizontally and the Enter key triggers the keyboard action instead of a line break.
 * @param keyboardType The type of software keyboard requested, such as text, number, email or password.
 * @param password Whether the value is a password: the input is single line and the value is hidden unless [passwordVisible].
 * @param passwordVisible Whether a [password] value is shown in clear text.
 * @param style Typography styling applied to the text field content. Defaults to [LocalTextStyle].
 * @param leadingIcon An optional composable slot rendering decorative action widgets or iconography assets at the front boundary of the input field.
 * @param trailingIcon An optional composable slot rendering action widgets or iconography assets at the end boundary of the input field.
 * @param isError Controls whether the input is in an error state.
 */
@Composable
fun Input(
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    value: String = "",
    onValueChange: (String) -> Unit = {},
    label: String? = null,
    maxLines: Int = Int.MAX_VALUE,
    keyboardType: KeyboardType = KeyboardType.Unspecified,
    password: Boolean = false,
    passwordVisible: Boolean = false,
    style: TextStyle = LocalTextStyle.current,
    leadingIcon: (@Composable () -> Unit)? = null,
    trailingIcon: (@Composable () -> Unit)? = null,
    isError: Boolean = false
) {
    if (password) PasswordInput(
        modifier = modifier,
        enabled = enabled,
        value = value,
        onValueChange = onValueChange,
        label = label,
        keyboardType = keyboardType,
        visible = passwordVisible,
        style = style,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        isError = isError
    ) else OutlinedTextField(
        modifier = modifier,
        enabled = enabled,
        value = value,
        onValueChange = onValueChange,
        label = label?.let { { Text(text = it, maxLines = 1) } },
        singleLine = maxLines == 1,
        maxLines = maxLines,
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        textStyle = style,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        isError = isError
    )
}

/**
 * A single line password input, hiding the value unless [visible].
 * The text it holds follows [value], and each edit is sent to [onValueChange].
 *
 * @param modifier The [Modifier] to be applied to the input.
 * @param enabled Controls whether the input accepts focus and changes.
 * @param value The password.
 * @param onValueChange Callback invoked with the edited password.
 * @param label An optional label shown inside the field and floating above the value once it has focus or content.
 * @param keyboardType The type of software keyboard requested.
 * @param visible Whether the password is shown in clear text.
 * @param style Typography styling applied to the text field content.
 * @param leadingIcon An optional composable slot at the start of the input.
 * @param trailingIcon An optional composable slot at the end of the input.
 * @param isError Controls whether the input is in an error state.
 */
@Composable
private fun PasswordInput(
    modifier: Modifier,
    enabled: Boolean,
    value: String,
    onValueChange: (String) -> Unit,
    label: String?,
    keyboardType: KeyboardType,
    visible: Boolean,
    style: TextStyle,
    leadingIcon: (@Composable () -> Unit)?,
    trailingIcon: (@Composable () -> Unit)?,
    isError: Boolean,
) {
    val state = rememberTextFieldState(initialText = value)
    val currentValue by rememberUpdatedState(newValue = value)
    val currentOnValueChange by rememberUpdatedState(newValue = onValueChange)

    LaunchedEffect(value) {
        if (state.text.toString() != value) state.setTextAndPlaceCursorAtEnd(text = value)
    }
    LaunchedEffect(state) {
        snapshotFlow { state.text.toString() }.collect { if (it != currentValue) currentOnValueChange(it) }
    }

    OutlinedSecureTextField(
        modifier = modifier,
        enabled = enabled,
        state = state,
        label = label?.let { { Text(text = it, maxLines = 1) } },
        keyboardOptions = KeyboardOptions(keyboardType = keyboardType),
        textObfuscationMode = if (visible) TextObfuscationMode.Visible else TextObfuscationMode.Hidden,
        textStyle = style,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        isError = isError
    )
}

@PreviewLightDark
@Composable
private fun InputPreview() = Preview {
    var value by remember { mutableStateOf(value = "") }
    Column(verticalArrangement = Arrangement.spacedBy(space = 8.dp)) {
        Input(
            enabled = true,
            value = value,
            onValueChange = { value = it },
            leadingIcon = { Icon(imageVector = Icons.Default.Search) }
        )
        Input(
            enabled = true,
            value = value,
            onValueChange = { value = it },
            maxLines = 10
        )
        Input(
            enabled = false,
            value = value,
            onValueChange = { value = it },
        )
        Input(
            isError = true,
            value = value,
            onValueChange = { value = it },
        )
        Input(
            value = "secret",
            password = true,
        )
        Input(
            value = "secret",
            password = true,
            passwordVisible = true,
        )
        Input(
            enabled = true,
            value = "A very very long text in this compose preview to test the line limits",
            maxLines = 1
        )
        Input(
            enabled = true,
            value = "A very very long text in this compose preview to test the line limits",
            maxLines = 3
        )
    }
}