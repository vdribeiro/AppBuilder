package com.app.builder.ui.navigation.login

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.deeplink.DeepLink
import com.app.builder.ui.InjectTranslations
import com.app.builder.ui.Preview
import com.app.builder.ui.core.overlay.Snackbar
import com.app.builder.ui.feature.account.Login
import com.app.builder.ui.getTranslation
import com.app.builder.ui.modifier.onKeyPress
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The user-facing Login Screen.
 *
 * @param store Provides the login screen state and receives its actions.
 */
@Composable
fun LoginScreen(store: Store<LoginScreenState, LoginScreenAction>) {
    val state by store.stateFlow.collectAsStateWithLifecycle()

    val router = LocalRouter.current

    val deepLink by DeepLink.deepLink.collectAsStateWithLifecycle()
    LaunchedEffect(key1 = deepLink) {
        val login = deepLink as? DeepLink.Login ?: return@LaunchedEffect
        DeepLink.consume(deepLink = login)
        store.send(action = LoginScreenAction.LoginWithTag(tagLogin = login.toTagLogin()))
    }

    Screen(
        onBackClick = { router.back() },
        snackbarHost = {
            state.message?.let {
                Snackbar(
                    message = getTranslation(key = it, args = state.messageArgs.toTypedArray()),
                    onDismiss = { store.send(action = LoginScreenAction.DismissMessage) }
                )
            }
        },
        contentAlignment = Alignment.Center
    ) {
        Login(
            modifier = Modifier.onKeyPress(
                keys = listOf(Key.Enter, Key.NumPadEnter),
                onKey = { store.send(action = LoginScreenAction.Submit) }
            ),
            loading = state.loading,
            username = state.username,
            onUsernameValueChange = { store.send(action = LoginScreenAction.UpdateUsername(username = it)) },
            password = state.password,
            onPasswordValueChange = { store.send(action = LoginScreenAction.UpdatePassword(password = it)) },
            passwordChangeRequired = state.passwordChangeRequired,
            newPassword = state.newPassword,
            onNewPasswordValueChange = { store.send(action = LoginScreenAction.UpdateNewPassword(newPassword = it)) },
            confirmPassword = state.confirmPassword,
            onConfirmPasswordValueChange = { store.send(action = LoginScreenAction.UpdateConfirmPassword(confirmPassword = it)) },
            pinRequired = state.pinRequired,
            pin = state.pin,
            pinLength = TagLogin.PIN_LENGTH,
            onPinValueChange = { store.send(action = LoginScreenAction.UpdatePin(pin = it)) },
            onPinCancel = { store.send(action = LoginScreenAction.CancelTagLogin) },
            onSubmit = { store.send(action = LoginScreenAction.Submit) }
        )
    }
}

/**
 * Maps a [DeepLink.Login] to the [TagLogin] it asks for.
 *
 * @return The corresponding [TagLogin] instance.
 */
private fun DeepLink.Login.toTagLogin(): TagLogin = TagLogin(
    userUuid = userUuid,
    secret = secret,
    identifier = identifier,
    latitude = latitude,
    longitude = longitude
)

@PreviewLightDark
@Composable
private fun LoginScreenLoadingPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "login_app_name" to "App Builder",
            "login_username" to "Username",
            "login_password" to "Password",
            "login_submit" to "Login"
        )
    )
    LoginScreen(
        store = previewStore(
            initialState = LoginScreenState(
                loading = true,
                username = "test@example.com",
                password = "password123"
            )
        )
    )
}

@PreviewLightDark
@Composable
private fun LoginScreenAllPreview() = Preview {
    InjectTranslations(
        translations = mapOf(
            "login_app_name" to "App Builder",
            "login_username" to "Username",
            "login_password" to "Password",
            "login_submit" to "Login"
        )
    )
    LoginScreen(
        store = previewStore(
            initialState = LoginScreenState(
                loading = false,
                username = "",
                password = ""
            )
        )
    )
}