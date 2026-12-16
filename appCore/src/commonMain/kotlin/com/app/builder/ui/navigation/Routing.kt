package com.app.builder.ui.navigation

import kotlinx.serialization.modules.SerializersModule
import kotlinx.serialization.modules.polymorphic
import androidx.compose.animation.ContentTransform
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.ProvidableCompositionLocal
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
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
import com.app.builder.ui.modifier.MouseClick
import com.app.builder.ui.modifier.onMouseClick
import com.app.builder.ui.navigation.scene.ListDetailSceneStrategy

/** CompositionLocal providing the current [Router]. */
val LocalRouter: ProvidableCompositionLocal<Router> = staticCompositionLocalOf { NoOpRouter() }

/**
 * The transition between scenes: a fade lasting two frames at 60 Hz, about 34 milliseconds, which is not noticeable.
 * [NavDisplay] forgets the scenes it has rendered only when it observes a transition finishing.
 * It observes none for a transition of no duration, leaving a scene that is no longer shown to keep an entry from being rendered where it is shown.
 */
private val shortestTransition: ContentTransform = fadeIn(animationSpec = tween(durationMillis = 34)) togetherWith fadeOut(animationSpec = tween(durationMillis = 34))

/**
 * Hosts the application navigation stack and renders the active screen.
 *
 * @param modifier Applied to the navigation container.
 * @param fallbackScreen The screen whose content is shown in place of an unregistered screen, including a shown screen whose entry stops being registered, leaving the backstack as it is. Its entry must be registered in [entryProviderScope]. When null, an unregistered screen throws.
 * @param decorate Draws the content of each screen, given the screen and its content, which it may show or replace. Shows the content by default.
 * @param entryProviderScope The [EntryProviderScope] for the navigation graph.
 */
@Composable
fun Navigation(
    modifier: Modifier = Modifier,
    fallbackScreen: NavKey? = null,
    decorate: @Composable (key: NavKey, content: @Composable () -> Unit) -> Unit = { _, content -> content() },
    entryProviderScope: EntryProviderScope<NavKey>.() -> Unit
) {
    val router = LocalRouter.current
    val listDetailSceneStrategy = remember { ListDetailSceneStrategy<NavKey>() }
    val entryProvider = fallbackEntryProvider(fallbackScreen = fallbackScreen, decorate = decorate, entryProviderScope = entryProviderScope)
    NavDisplay(
        modifier = modifier
            .navigationHandler(onBack = { router.back() })
            .imePadding(),
        onBack = { router.back() },
        backStack = router.backStack,
        transitionSpec = { shortestTransition },
        popTransitionSpec = { shortestTransition },
        predictivePopTransitionSpec = { shortestTransition },
        sceneStrategies = listOf(
            listDetailSceneStrategy,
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
 * Builds the entry provider of the navigation graph, resolving an unregistered screen to an entry showing the content of [fallbackScreen].
 * Each entry draws the content its screen resolves to in the latest [entryProviderScope], so a shown screen that stops being registered shows the fallback screen in its place,
 * and its own content again once it is registered, while the backstack stays as it is.
 * The content key and metadata of an entry are those its screen resolved to when the entry was created.
 *
 * @param fallbackScreen The screen whose content is shown in place of an unregistered screen. When null, or when it is unregistered itself, an unregistered screen throws.
 * @param decorate Draws the content of each screen, given the screen and its content.
 * @param entryProviderScope The [EntryProviderScope] for the navigation graph.
 * @return The entry provider.
 */
@Composable
private fun fallbackEntryProvider(
    fallbackScreen: NavKey?,
    decorate: @Composable (key: NavKey, content: @Composable () -> Unit) -> Unit,
    entryProviderScope: EntryProviderScope<NavKey>.() -> Unit
): (NavKey) -> NavEntry<NavKey> {
    val registered = entryProvider { entryProviderScope() }
    val provider = entryProvider(fallback = { key ->
        if (fallbackScreen == null) throw IllegalStateException("Unknown screen $key")
        val fallback = registered(fallbackScreen)
        NavEntry(key = key, contentKey = "$FALLBACK_CONTENT_KEY:$key", metadata = fallback.metadata) { fallback.Content() }
    }) {
        entryProviderScope()
    }
    val latestProvider by rememberUpdatedState(newValue = provider)
    val latestDecorate by rememberUpdatedState(newValue = decorate)
    return remember {
        { key ->
            val entry = latestProvider(key)
            NavEntry(key = key, contentKey = entry.contentKey, metadata = entry.metadata) { latestDecorate(key) { latestProvider(key).Content() } }
        }
    }
}

/** Prefix of the content key of an entry showing the fallback screen, keeping its state apart from the state of the unregistered screen it stands in for. */
private const val FALLBACK_CONTENT_KEY = "fallback"
