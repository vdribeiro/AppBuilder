package com.app.builder.ui.navigation.error

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.tooling.preview.PreviewLightDark
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.Application
import com.app.builder.core.config.ClientFlags
import com.app.builder.ui.LocalApplicationState
import com.app.builder.ui.Preview
import com.app.builder.ui.component.bar.TopActionBar
import com.app.builder.ui.component.container.Feedback
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Router
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.navigation.authenticatedScreen
import com.app.builder.ui.navigation.loadingScreen
import com.app.builder.ui.navigation.unauthenticatedScreen
import com.app.builder.ui.screen.Screen
import com.app.builder.ui.store.Store
import com.app.builder.ui.store.previewStore

/**
 * The Error Screen.
 *
 * @param store Provides the error screen state.
 */
@Composable
fun ErrorScreen(store: Store<ErrorScreenState, Unit>) {
    val state by store.stateFlow.collectAsStateWithLifecycle()
    val router = LocalRouter.current
    val appState = LocalApplicationState.current
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()

    val startScreen = remember(key1 = appState, key2 = flags) {
        when (appState) {
            Application.State.INACTIVE, Application.State.UPDATE_REQUIRED, Application.State.LOADING -> loadingScreen
            Application.State.UNAUTHENTICATED -> unauthenticatedScreen
            Application.State.AUTHENTICATED -> authenticatedScreen
        }
    }
    val onBackClick: (() -> Unit)? = when {
        !state.error -> {
            { router.back() }
        }

        startScreen is Screen.Error -> null
        else -> {
            { router.navigate(screen = startScreen, option = Router.NavOption.CLEAR) }
        }
    }

    Screen(
        onBackClick = onBackClick,
        topBar = {
            TopActionBar(
                title = "feedback_title",
                onBackClick = onBackClick
            )
        }
    ) {
        Feedback(
            logs = state.logs,
            error = state.error
        )
    }
}

@PreviewLightDark
@Composable
private fun ErrorScreenPreview() = Preview {
    ErrorScreen(
        store = previewStore(initialState = ErrorScreenState(error = true, logs = "Some very interesting logs")),
    )
}
