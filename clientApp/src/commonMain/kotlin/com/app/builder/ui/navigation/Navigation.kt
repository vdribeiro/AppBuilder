package com.app.builder.ui.navigation

import kotlin.uuid.Uuid
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.app.builder.Application
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.EntityType
import com.app.builder.domain.deeplink.DeepLink
import com.app.builder.domain.gateway.UseCases
import com.app.builder.ui.LocalApplicationState
import com.app.builder.ui.lifecycle.HostViewModelStoreOwner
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
 *
 * @param modifier The [Modifier] applied to the layout surface of the navigation container.
 * @param useCases The session validated use cases.
 */
@Composable
fun AuthenticatedNavigation(
    modifier: Modifier = Modifier,
    useCases: UseCases?,
) {
    val flags by ClientFlags.flow.collectAsStateWithLifecycle()
    HostViewModelStoreOwner(key = useCases) {
        Navigation(
            modifier = modifier,
            fallbackScreen = Screen.Error(error = true),
            entryProviderScope = {
                errorProvider()
                if (useCases == null) return@Navigation
                configsProvider(useCases = useCases)
                if (flags.home) homeProvider(useCases = useCases)
                if (flags.userProfile) userProfileProvider(useCases = useCases)
                if (flags.easterEggs) easterEggProvider()
                if (flags.help) helpProvider()
                if (flags.design) designProvider(useCases = useCases)
                if (flags.translations) translationsProvider(useCases = useCases)
                if (flags.users) userProvider(useCases = useCases)
                if (flags.deviceLocations) deviceLocationProvider(useCases = useCases)
                if (flags.nfc) nfcProvider(useCases = useCases)
                if (flags.camera) cameraProvider(useCases = useCases)
                if (flags.deviceFiles) deviceFilesProvider(useCases = useCases)
                if (flags.audio) audioProvider(useCases = useCases)
                if (flags.notifications) pushProvider(useCases = useCases)
                if (flags.registries) registryProvider(useCases = useCases)
                if (flags.tasks) taskProvider(useCases = useCases)
                if (flags.timePunches) timePunchProvider(useCases = useCases)
                if (flags.buildings) buildingProvider(useCases = useCases)
                if (flags.equipments) equipmentProvider(useCases = useCases)
                if (flags.materials) materialProvider(useCases = useCases)
            }
        )
    }
}

/** Applies each deep link to the current router while the user is authenticated. A deep link sent before that is applied once the user is authenticated. */
@Composable
fun DeepLinks() {
    val router = LocalRouter.current
    val appState = LocalApplicationState.current
    LaunchedEffect(key1 = router, key2 = appState) {
        if (appState != Application.State.AUTHENTICATED) return@LaunchedEffect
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
        EntityType.ACCOUNT -> listOf(Screen.Login)
        EntityType.USER -> buildList<Screen> { add(Screen.UserList); entityUuid?.let { add(Screen.UserDetail(uuid = it.toString())) } }
        EntityType.DEVICE_LOCATION -> buildList<Screen> { add(Screen.DeviceLocationList); entityUuid?.let { add(Screen.DeviceLocationDetail(uuid = it.toString())) } }
        EntityType.NFC -> listOf(Screen.NFC)
        EntityType.CAMERA -> listOf(Screen.Camera)
        EntityType.AUDIO -> listOf(Screen.Audio)
        EntityType.DEVICE_FILE -> listOf(Screen.DeviceFiles)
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
    if (backStack.isNotEmpty()) router.backStack.apply {
        clear()
        addAll(elements = backStack)
    }
}
