package com.app.builder.ui.navigation.userprofile

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.domain.TagLogin
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.feature.account.ChangePin
import com.app.builder.ui.getTranslation
import com.app.builder.ui.modifier.onKeyPress
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Change PIN Screen, where the current user sets, changes or removes the PIN their tag asks for.
 *
 * @param store Provides the change PIN screen state and receives its actions.
 */
@Composable
fun ChangePinScreen(store: Store<ChangePinScreenState, ChangePinScreenAction>) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    val router = LocalRouter.current

    Screen(
        onBackClick = { router.back() },
        topBar = {
            TopActionBar(
                title = "change_pin_title",
                onBackClick = { router.back() }
            )
        },
        snackbarHost = {
            state.message?.let {
                Snackbar(
                    message = getTranslation(key = it, args = state.messageArgs.toTypedArray()),
                    onDismiss = { store.send(action = ChangePinScreenAction.DismissMessage) }
                )
            }
        },
        contentAlignment = Alignment.Center
    ) {
        ChangePin(
            modifier = Modifier.onKeyPress(
                keys = listOf(Key.Enter, Key.NumPadEnter),
                onKey = { store.send(action = ChangePinScreenAction.Submit) }
            ),
            loading = state.loading,
            pinSet = state.pinSet,
            password = state.password.takeIf { state.passwordAllowed },
            onPasswordValueChange = { store.send(action = ChangePinScreenAction.UpdatePassword(password = it)) },
            currentPin = state.currentPin.takeIf { !state.passwordAllowed && state.pinSet },
            onCurrentPinValueChange = { store.send(action = ChangePinScreenAction.UpdateCurrentPin(pin = it)) },
            pin = state.pin,
            onPinValueChange = { store.send(action = ChangePinScreenAction.UpdatePin(pin = it)) },
            confirmPin = state.confirmPin,
            onConfirmPinValueChange = { store.send(action = ChangePinScreenAction.UpdateConfirmPin(pin = it)) },
            pinLength = TagLogin.PIN_LENGTH,
            onSubmit = { store.send(action = ChangePinScreenAction.Submit) },
            onRemove = if (state.removable) {
                { store.send(action = ChangePinScreenAction.Remove) }
            } else null
        )
    }
}

@PreviewLightDark
@Composable
private fun ChangePinScreenPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "change_pin_title" to "Tag PIN",
            "change_pin_set" to "Your tag asks for this PIN when you log in with it.",
            "change_pin_password" to "Password",
            "change_pin_new" to "New PIN",
            "change_pin_confirm" to "Confirm PIN",
            "change_pin_submit" to "Submit",
            "change_pin_remove" to "Remove PIN",
            "change_pin_failed" to "Unable to change the PIN"
        )
    )
    ChangePinScreen(
        store = previewStore(
            initialState = ChangePinScreenState(
                pinSet = true,
                removable = true,
                password = "password123",
                pin = "123456",
                confirmPin = "123456",
                message = "change_pin_failed"
            )
        )
    )
}
