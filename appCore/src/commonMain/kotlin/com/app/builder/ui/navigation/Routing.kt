package com.app.builder.ui.navigation

import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.UriHandler
import androidx.lifecycle.viewmodel.navigation3.rememberViewModelStoreNavEntryDecorator
import androidx.navigation3.runtime.EntryProviderScope
import androidx.navigation3.runtime.NavBackStack
import androidx.navigation3.runtime.NavEntry
import androidx.navigation3.runtime.NavKey
import androidx.navigation3.runtime.entryProvider
import androidx.navigation3.runtime.rememberNavBackStack
import androidx.navigation3.runtime.rememberSaveableStateHolderNavEntryDecorator
import androidx.navigation3.ui.NavDisplay
import androidx.navigationevent.NavigationEventInfo
import androidx.navigationevent.compose.NavigationBackHandler
import androidx.navigationevent.compose.rememberNavigationEventState
import androidx.savedstate.serialization.SavedStateConfiguration
import com.app.builder.core.devicelocation.mapUri
import com.app.builder.core.devicelocation.webMapUri
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.ui.modifier.MouseClick
import com.app.builder.ui.modifier.onMouseClick
import com.app.builder.ui.navigation.scene.SplitSceneStrategy

/** CompositionLocal providing the current [Router]. */
val LocalRouter: ProvidableCompositionLocal<Router> = staticCompositionLocalOf { NoOpRouter() }

/**
 * Hosts the application navigation stack and renders the active screen.
 *
 * @param modifier Applied to the navigation container.
 * @param fallbackScreen The screen navigated to when the backstack yields an unknown destination, including a shown screen whose entry stops being registered. Its entry must be registered in [entryProviderScope]. When null, an unknown destination throws.
 * @param entryProviderScope The [EntryProviderScope] for the navigation graph.
 */
@Composable
fun Navigation(
    modifier: Modifier = Modifier,
    fallbackScreen: NavKey? = null,
    entryProviderScope: EntryProviderScope<NavKey>.() -> Unit
) {
    val router = LocalRouter.current
    val splitSceneStrategy = remember { SplitSceneStrategy<NavKey>() }
    val entryProvider = fallbackEntryProvider(router = router, fallbackScreen = fallbackScreen, entryProviderScope = entryProviderScope)
    NavDisplay(
        modifier = modifier
            .navigationHandler(onBack = { router.back() })
            .imePadding(),
        onBack = { router.back() },
        backStack = router.backStack,
        transitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        popTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        predictivePopTransitionSpec = { EnterTransition.None togetherWith ExitTransition.None },
        sceneStrategies = listOf(
            splitSceneStrategy,
        ),
        entryDecorators = listOf(
            rememberSaveableStateHolderNavEntryDecorator(),
            rememberViewModelStoreNavEntryDecorator()
        ),
        entryProvider = entryProvider
    )
}

/**
 * Intercepts hardware back gestures.
 *
 * @param onBack Invoked when a back event completes.
 */
@Composable
fun NavigationHandler(onBack: () -> Unit) {
    NavigationBackHandler(
        state = rememberNavigationEventState(currentInfo = NavigationEventInfo.None),
        onBackCompleted = { onBack() }
    )
}

/**
 * Intercepts hardware mouse back button clicks.
 *
 * @param onBack Invoked when the back button is clicked.
 * @return The modifier with the mouse back button listener attached.
 */
fun Modifier.navigationHandler(onBack: () -> Unit): Modifier =
    onMouseClick(mouseClicks = listOf(element = MouseClick.BACK)) { onBack() }

/**
 * Creates a savable [Router] initialized with the provided screens, automatically handling polymorphic serialization for the sealed screen type [T].
 *
 * @param initialStack The screens to seed the router's back stack with.
 * @return The remembered [Router].
 */
@Composable
inline fun <reified T: NavKey> rememberRouter(initialStack: List<T>): Router {
    val backStack: NavBackStack<NavKey> = rememberNavBackStack(
        configuration = SavedStateConfiguration {
            serializersModule = SerializersModule {
                polymorphic(baseClass = NavKey::class) { subclassesOfSealed<T>() }
            }
        },
        *initialStack.toTypedArray()
    )
    return remember { Navigator(backStack = backStack) }
}

/**
 * Safely attempts to open a [uri] using the provided [UriHandler].
 * This extension function provides a wrapper around [UriHandler.openUri] to handle common failures gracefully, such as:
 * - Null URI strings.
 * - Malformed or invalid URI formats.
 * - Lack of a corresponding application on the device to handle the URI.
 *
 * If the operation fails, the error is captured and logged instead of crashing the application.
 *
 * @param uri The string representation of the URI to open.
 * @return true if the uri was opened successfully, false otherwise.
 */
fun UriHandler.open(uri: String?): Boolean = runCatching {
    uri ?: throw IllegalArgumentException("Uri is null")
    openUri(uri = uri)
}.onFailure {
    Telemetry.error(tag = "Routing", message = "Unable to open uri: $uri", throwable = it)
}.isSuccess

/**
 * Shows a place in the map app of this platform, or on the Google Maps website when no app opens it: the point at [latitude] and [longitude] when both are given, or else a search for [address].
 * Nothing is opened without both coordinates and with a blank address.
 *
 * @param latitude The latitude in degrees, or `null` when unknown.
 * @param longitude The longitude in degrees, or `null` when unknown.
 * @param address The postal address, or `null` when unknown.
 * @return true if the place was opened, false otherwise.
 */
fun UriHandler.openMap(latitude: Double?, longitude: Double?, address: String?): Boolean {
    val uri = mapUri(latitude = latitude, longitude = longitude, address = address) ?: return false
    val webUri = webMapUri(latitude = latitude, longitude = longitude, address = address)
    return open(uri = uri) || (webUri != uri && open(uri = webUri))
}

/**
 * Builds the entry provider of the navigation graph and navigates to [fallbackScreen] when the top of the backstack is an unregistered screen.
 *
 * @param router The [Router] holding the backstack.
 * @param fallbackScreen The screen navigated to on an unregistered screen. When null, an unregistered screen throws.
 * @param entryProviderScope The [EntryProviderScope] for the navigation graph.
 * @return The entry provider, resolving an unregistered screen to an entry marked with [UNREGISTERED].
 */
@Composable
private fun fallbackEntryProvider(
    router: Router,
    fallbackScreen: NavKey?,
    entryProviderScope: EntryProviderScope<NavKey>.() -> Unit
): (NavKey) -> NavEntry<NavKey> {
    val entryProvider = entryProvider(fallback = {
        if (fallbackScreen == null) throw IllegalStateException("Unknown screen $it")
        NavEntry(key = it, metadata = mapOf(UNREGISTERED to true)) {
            LaunchedEffect(key1 = Unit) { router.navigate(screen = fallbackScreen, option = Router.NavOption.CLEAR) }
        }
    }) {
        entryProviderScope()
    }
    val unregistered = fallbackScreen != null && router.backStack.lastOrNull()?.let { entryProvider(it).metadata[UNREGISTERED] } == true
    if (fallbackScreen != null && unregistered) LaunchedEffect(key1 = Unit) {
        router.navigate(screen = fallbackScreen, option = Router.NavOption.CLEAR)
    }
    return entryProvider
}

/** Metadata key marking the entry of an unregistered screen. */
private const val UNREGISTERED = "unregistered"
