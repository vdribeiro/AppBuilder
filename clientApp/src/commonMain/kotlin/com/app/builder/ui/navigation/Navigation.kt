package com.app.builder.ui.navigation

import kotlin.uuid.Uuid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.Account
import com.app.builder.domain.EntityType
import com.app.builder.domain.deeplink.DeepLink
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.component.navigation.NavigationRoute
import com.app.builder.ui.lifecycle.HostViewModelStoreOwner
import com.app.builder.ui.navigation.account.accountProvider
import com.app.builder.ui.navigation.audio.audioProvider
import com.app.builder.ui.navigation.building.buildingProvider
import com.app.builder.ui.navigation.camera.cameraProvider
import com.app.builder.ui.navigation.configs.configsProvider
import com.app.builder.ui.navigation.design.designProvider
import com.app.builder.ui.navigation.devicefiles.deviceFilesProvider
import com.app.builder.ui.navigation.devicelocation.deviceLocationProvider
import com.app.builder.ui.navigation.easteregg.easterEggProvider
import com.app.builder.ui.navigation.equipment.equipmentProvider
import com.app.builder.ui.navigation.error.errorProvider
import com.app.builder.ui.navigation.help.helpProvider
import com.app.builder.ui.navigation.home.homeProvider
import com.app.builder.ui.navigation.login.authenticationProvider
import com.app.builder.ui.navigation.material.materialProvider
import com.app.builder.ui.navigation.nfc.nfcProvider
import com.app.builder.ui.navigation.push.pushProvider
import com.app.builder.ui.navigation.registry.registryProvider
import com.app.builder.ui.navigation.splash.SplashScreen
import com.app.builder.ui.navigation.task.taskProvider
import com.app.builder.ui.navigation.timepunch.timePunchProvider
import com.app.builder.ui.navigation.translations.translationsProvider
import com.app.builder.ui.navigation.user.userProvider
import com.app.builder.ui.navigation.userprofile.userProfileProvider

/** The screen to show while the use cases are loading. */
val loadingScreen: Screen = Screen.Splash

/** The screen to land on once loaded, for a session that isn't authenticated yet. */
val unauthenticatedScreen: Screen
    get() = when {
        ClientFlags.value.home -> Screen.Home
        ClientFlags.value.login -> Screen.Login
        else -> Screen.Error(error = true)
    }

/** The screen to land on once loaded, for an authenticated session. */
val authenticatedScreen: Screen
    get() = when {
        ClientFlags.value.home -> Screen.Home
        ClientFlags.value.userProfile -> Screen.UserProfile
        else -> Screen.Error(error = true)
    }

/**
 * The navigation host shown while the use cases are loading.
 *
 * @param modifier The [Modifier] applied to the layout surface of the navigation container.
 */
@Composable
fun LoadingNavigation(
    modifier: Modifier = Modifier,
) {
    Navigation(
        modifier = modifier,
        fallbackScreen = Screen.Error(error = true),
        entryProviderScope = {
            errorProvider()
            entry<Screen.Splash> { SplashScreen() }
        }
    )
}

/**
 * The navigation host for the unauthenticated pathways.
 *
 * @param modifier The [Modifier] applied to the layout surface of the navigation container.
 * @param useCases The unauthenticated use cases.
 */
@Composable
fun UnauthenticatedNavigation(
    modifier: Modifier = Modifier,
    useCases: UseCases?
) {
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()
    HostViewModelStoreOwner(key = useCases) {
        Navigation(
            modifier = modifier,
            fallbackScreen = Screen.Error(error = true),
            entryProviderScope = {
                errorProvider()
                if (useCases == null) return@Navigation
                if (flags.home) homeProvider(useCases = useCases)
                if (flags.userProfile) userProfileProvider(useCases = useCases)
                if (flags.easterEggs) easterEggProvider()
                if (flags.login) authenticationProvider(useCases = useCases)
            }
        )
    }
}

/**
 * The navigation host for the session validated pathways.
 * Each screen is registered by its client flag, and a screen whose [NavigationRoute] needs a permission also needs the account to have it.
 * The user screens are the exception, registered by their client flag alone, since the server gives every user their own user without a permission.
 *
 * @param modifier The [Modifier] applied to the layout surface of the navigation container.
 * @param useCases The session validated use cases.
 * @param account The current user's account, whose permissions decide the screens registered, or `null`, which registers none of the screens checked against their [NavigationRoute].
 */
@Composable
fun AuthenticatedNavigation(
    modifier: Modifier = Modifier,
    useCases: UseCases?,
    account: Account?,
) {
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()
    HostViewModelStoreOwner(key = useCases) {
        Navigation(
            modifier = modifier,
            fallbackScreen = Screen.Error(error = true),
            entryProviderScope = {
                errorProvider()
                if (useCases == null) return@Navigation
                if (flags.home) homeProvider(useCases = useCases)
                if (flags.userProfile) userProfileProvider(useCases = useCases)
                if (flags.easterEggs) easterEggProvider()
                if (flags.help) helpProvider()
                if (flags.design) designProvider(useCases = useCases)
                if (NavigationRoute.USER.permits(account = account, flags = flags)) userProvider(useCases = useCases)
                if (NavigationRoute.ACCOUNT.permits(account = account, flags = flags)) accountProvider(useCases = useCases)
                if (NavigationRoute.CONFIG.permits(account = account, flags = flags)) configsProvider(useCases = useCases)
                if (NavigationRoute.TRANSLATION.permits(account = account, flags = flags)) translationsProvider(useCases = useCases)
                if (NavigationRoute.DEVICE_LOCATION.permits(account = account, flags = flags)) deviceLocationProvider(useCases = useCases)
                if (NavigationRoute.NFC.permits(account = account, flags = flags)) nfcProvider(useCases = useCases)
                if (NavigationRoute.CAMERA.permits(account = account, flags = flags)) cameraProvider(useCases = useCases)
                if (NavigationRoute.DEVICE_FILE.permits(account = account, flags = flags)) deviceFilesProvider(useCases = useCases)
                if (NavigationRoute.AUDIO.permits(account = account, flags = flags)) audioProvider(useCases = useCases)
                if (NavigationRoute.NOTIFICATION.permits(account = account, flags = flags)) pushProvider(useCases = useCases)
                if (NavigationRoute.REGISTRY.permits(account = account, flags = flags)) registryProvider(useCases = useCases)
                if (NavigationRoute.TASK.permits(account = account, flags = flags)) taskProvider(useCases = useCases)
                if (NavigationRoute.TIME_PUNCH.permits(account = account, flags = flags)) timePunchProvider(useCases = useCases)
                if (NavigationRoute.BUILDING.permits(account = account, flags = flags)) buildingProvider(useCases = useCases)
                if (NavigationRoute.EQUIPMENT.permits(account = account, flags = flags)) equipmentProvider(useCases = useCases)
                if (NavigationRoute.MATERIAL.permits(account = account, flags = flags)) materialProvider(useCases = useCases)
            }
        )
    }
}

/** Applies each deep link to the current router. A deep link sent before this is composed is applied once it is. */
@Composable
fun DeepLinks() {
    val router = LocalRouter.current
    LaunchedEffect(key1 = router) {
        DeepLink.deepLinks.collect { deepLink ->
            when (deepLink) {
                is DeepLink.Entity -> setBackStack(
                    router = router,
                    entityType = deepLink.entityType,
                    entityUuid = deepLink.entityUuid
                )
            }
        }
    }
}

/**
 * Converts entity information to a synthetic backstack.
 *
 * @param router Navigation router to set the synthetic backstack.
 * @param entityType The domain type of the entity.
 * @param entityUuid The unique UUID of the entity.
 */
private fun setBackStack(
    router: Router,
    entityType: EntityType,
    entityUuid: Uuid?
) {
    val backStack = when (entityType) {
        EntityType.CLIENT_FLAG,
        EntityType.CLIENT_CONFIG,
        EntityType.SERVER_FLAG,
        EntityType.SERVER_CONFIG -> listOf(Screen.Configs)

        EntityType.REGISTRY -> buildList<Screen> { add(Screen.RegistryList); entityUuid?.let { add(Screen.RegistryDetail(uuid = it.toString())) } }
        EntityType.NOTIFICATION -> listOf(Screen.Push)
        EntityType.TRANSLATION -> listOf(Screen.Translations)
        EntityType.ACCOUNT -> buildList<Screen> { add(Screen.AccountList); entityUuid?.let { add(Screen.AccountDetail(uuid = it.toString())) } }
        EntityType.USER -> buildList<Screen> { add(Screen.UserList); entityUuid?.let { add(Screen.UserDetail(uuid = it.toString())) } }
        EntityType.DEVICE_LOCATION -> buildList<Screen> { add(Screen.DeviceLocationList); entityUuid?.let { add(Screen.DeviceLocationDetail(uuid = it.toString())) } }
        EntityType.TIME_PUNCH -> buildList<Screen> { add(Screen.TimePunchList); entityUuid?.let { add(Screen.TimePunchDetail(uuid = it.toString())) } }
        EntityType.TASK -> buildList<Screen> { add(Screen.TaskList); entityUuid?.let { add(Screen.TaskDetail(uuid = it.toString())) } }
        EntityType.FILE -> emptyList()
        EntityType.BUILDING -> buildList<Screen> { add(Screen.BuildingList); entityUuid?.let { add(Screen.BuildingDetail(uuid = it.toString())) } }
        EntityType.EQUIPMENT -> buildList<Screen> { add(Screen.EquipmentList); entityUuid?.let { add(Screen.EquipmentDetail(uuid = it.toString())) } }
        EntityType.MATERIAL -> buildList<Screen> { add(Screen.MaterialList); entityUuid?.let { add(Screen.MaterialDetail(uuid = it.toString())) } }
        EntityType.BUILDING_EQUIPMENT -> listOf(Screen.BuildingList)
        EntityType.BUILDING_MATERIAL -> listOf(Screen.BuildingList)
        EntityType.BUILDING_USER -> listOf(Screen.BuildingList)
        EntityType.EQUIPMENT_USER -> listOf(Screen.EquipmentList)
    }
    if (backStack.isNotEmpty()) router.set(screens = backStack)
}
