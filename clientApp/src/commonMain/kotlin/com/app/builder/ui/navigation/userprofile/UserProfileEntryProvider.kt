package com.app.builder.ui.navigation.userprofile

import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavKey
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.navigation.LocalRouter
import com.app.builder.ui.navigation.Screen

/**
 * The user profile routes.
 *
 * @param useCases The use cases.
 */
fun EntryProviderScope<NavKey>.userProfileProvider(useCases: UseCases) {
    entry<Screen.UserProfile> {
        UserProfileScreen(
            store = viewModel { UserProfileScreenStore(state = UserProfileScreenState(), authenticationUseCases = useCases.authenticationUseCases, translationUseCases = useCases.translationUseCases) },
        )
    }
    entry<Screen.EditProfile> {
        val router = LocalRouter.current
        EditProfileScreen(
            store = viewModel {
                EditProfileScreenStore(
                    state = EditProfileScreenState(),
                    router = router,
                    authenticationUseCases = useCases.authenticationUseCases,
                    userUseCases = useCases.userUseCases
                )
            },
        )
    }
    entry<Screen.NotificationPreferences> {
        NotificationPreferencesScreen(
            store = viewModel { NotificationPreferencesScreenStore(state = NotificationPreferencesScreenState(), pushUseCases = useCases.pushUseCases) },
        )
    }
    entry<Screen.ChangePassword> {
        val router = LocalRouter.current
        ChangePasswordScreen(
            store = viewModel { ChangePasswordScreenStore(state = ChangePasswordScreenState(), router = router, authenticationUseCases = useCases.authenticationUseCases) },
        )
    }
    entry<Screen.ChangePin> {
        val router = LocalRouter.current
        ChangePinScreen(
            store = viewModel { ChangePinScreenStore(state = ChangePinScreenState(), router = router, authenticationUseCases = useCases.authenticationUseCases) },
        )
    }
}
