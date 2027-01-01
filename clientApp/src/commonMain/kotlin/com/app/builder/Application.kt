package com.app.builder

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import io.ktor.client.engine.HttpClientEngine
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import app.cash.sqldelight.db.SqlDriver
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.LazyData
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.devicelocation.DeviceLocationProvider
import com.app.builder.core.kotlin.removeWhitespaces
import com.app.builder.core.locale.DEFAULT_LANGUAGE
import com.app.builder.core.locale.Language
import com.app.builder.core.locale.getDeviceLanguage
import com.app.builder.core.nfc.NfcController
import com.app.builder.core.nfc.TagProvider
import com.app.builder.core.platform.appDataPath
import com.app.builder.core.platform.developmentMode
import com.app.builder.core.platform.platform
import com.app.builder.core.telemetry.Console
import com.app.builder.core.telemetry.PlatformLogger
import com.app.builder.core.telemetry.SentryLogger
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.DatabaseFactory.Companion.DATABASE_FILE
import com.app.builder.data.database.DatabaseOwnership
import com.app.builder.data.database.NoOpSqlDriver
import com.app.builder.data.database.createSqlDriver
import com.app.builder.data.database.reset
import com.app.builder.data.database.resetIfOutdated
import com.app.builder.data.http.NoOpHttpClientEngine
import com.app.builder.data.http.RequiredUpdate
import com.app.builder.data.http.createHttpEngine
import com.app.builder.data.resource.JsonResource
import com.app.builder.data.resource.loadResource
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.CoreFile
import com.app.builder.data.storage.clearCache
import com.app.builder.data.storage.file.DeviceInfoFile
import com.app.builder.data.storage.files
import com.app.builder.data.storage.logFiles
import com.app.builder.data.theme.CustomTheme
import com.app.builder.data.theme.ThemeCache
import com.app.builder.data.translation.TranslationCache
import com.app.builder.domain.account.Account
import com.app.builder.domain.deeplink.DeepLink
import com.app.builder.domain.push.PushPayload
import com.app.builder.domain.push.PushProvider
import com.app.builder.domain.push.show
import com.app.builder.domain.translation.decodeTranslations
import com.app.builder.ui.component.navigation.NavigationOrder
import com.app.builder.ui.core.image.clearImageCache
import com.app.builder.ui.push.RegisterBroadcastLifecycle
import com.app.builder.ui.push.RegisterPushLifecycle
import database.AppDatabase

/** Singleton entry point that initializes the dependencies graph, telemetry and services. */
object Application {

    private const val TAG = "Application"

    /** Application state. */
    enum class State {
        INACTIVE,
        UPDATE_REQUIRED,
        LOADING,
        UNAUTHENTICATED,
        AUTHENTICATED
    }

    /** Scope for application-wide background tasks. */
    private val scope by lazy { CoroutineScope(context = SupervisorJob()) }

    /** Guards concurrent start()/stop() transitions. */
    private val mutex by lazy { Mutex() }

    /** Guards [updateState], so each update reads the sources and writes [state] without another update in between. */
    private val stateMutex by lazy { Mutex() }

    /** The app job. */
    private var appJob: Job? = null

    /** The job requesting syncs. */
    private var syncJob: Job? = null

    /** The job starting and releasing the application as the database ownership changes. */
    private var ownershipJob: Job? = null

    /** Backing state for the [Dependency.AppGraph] graph. */
    private val _dependency: MutableStateFlow<Dependency.AppGraph?> = MutableStateFlow(value = null)
    /** Flow emitting the initialized [Dependency.AppGraph] graph. */
    val dependency: StateFlow<Dependency.AppGraph?> = _dependency.asStateFlow()

    /** Backing state for the [Dependency.UserGraph] graph. */
    private val _userDependency: MutableStateFlow<Dependency.UserGraph?> = MutableStateFlow(value = null)
    /** Flow emitting the initialized [Dependency.UserGraph] graph. */
    val userDependency: StateFlow<Dependency.UserGraph?> = _userDependency.asStateFlow()

    /** Backing state for [account]. */
    private val _account: MutableStateFlow<Account?> = MutableStateFlow(value = null)
    /** Flow emitting the current user's account, with its latest permissions, or `null` while no user is logged in. */
    val account: StateFlow<Account?> = _account.asStateFlow()

    /** Whether the current user's account was read since the services started, which tells a device without a logged in user from one whose user is not read yet. */
    private val accountLoaded: MutableStateFlow<Boolean> = MutableStateFlow(value = false)

    /** Backing state for [state]. */
    private val _state: MutableStateFlow<State> = MutableStateFlow(value = State.LOADING)
    /** The state of the application, set together with the database ownership, the [RequiredUpdate], its [dependency] and [userDependency] graphs and the first read of the current user's account. */
    val state: StateFlow<State> = _state.asStateFlow()

    /** Lazily initializes the [App] info. */
    private val app by lazy {
        App.setInfo(
            id = AppInfo.ID,
            name = AppInfo.NAME,
            version = AppInfo.VERSION,
            versionNumber = AppInfo.VERSION_NUMBER
        )
    }

    /** Lazily initializes the telemetry engines. */
    private val telemetry by lazy {
        Telemetry.engines = buildList {
            if (developmentMode) add(element = PlatformLogger)
            if (!developmentMode && SentryConfig.dsn.isNotEmpty()) {
                val sentryLogger = SentryLogger.init(
                    options = SentryLogger.Options(
                        dsn = SentryConfig.dsn.decodeToString(),
                        release = "${AppInfo.NAME.lowercase().removeWhitespaces()}@${AppInfo.VERSION}"
                    )
                )
                add(element = sentryLogger)
            }
            add(element = Console)
        }
        Telemetry.info(tag = TAG, message = "Telemetry set")
    }

    /** Dependency app graph. */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal var appGraph: LazyData<Dependency.AppGraph> = LazyData { createDependency() }

    /** Resets the application. */
    suspend fun reset() = scope.launch(context = Dispatcher.IO) {
        Telemetry.info(tag = TAG, message = "Resetting application")
        stop()
        appGraph.get().reset()
        start()
    }.join()

    /** Clears the application. */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal suspend fun Dependency.AppGraph.reset() {
        Dependency.getAll().forEach { it.stop() }
        Dependency.clearAll()
        sqlDriver.reset()
        files.forEach { it.reset() }
        ClientFlags.reset()
        ClientConfigs.reset()
        ServerFlags.reset()
        ServerConfigs.reset()
        RequiredUpdate.reset()
        PushProvider.reset()
        TagProvider.reset()
        DeepLink.reset()
        clearImageCache()
        clearCache()
        TranslationCache.reset()
        ThemeCache.reset()
        Language.reset()
        NfcController.Switch.reset()
        DeviceLocationProvider.Switch.reset()
        NavigationOrder.reset()
    }

    /** Stops the application, and stops following the database ownership, suspending until its services have fully canceled. */
    suspend fun stop() = withContext(context = Dispatcher.IO) {
        ownershipJob?.cancelAndJoin()
        ownershipJob = null
        stopServices()
    }

    /** Stops all application services, suspending until they have fully canceled. */
    private suspend fun stopServices() = withContext(context = Dispatcher.IO) {
        mutex.withLock {
            appJob?.cancelAndJoin()
            appJob = null
            _userDependency.value?.stop()
            _userDependency.update { null }
            _account.update { null }
            accountLoaded.update { false }
            updateState()
            _dependency.value?.stop()
            _dependency.update { null }
            updateState()
        }
    }

    /** Stops all application services and closes the database, so another running instance of the app can open it. Starting the services again opens it again. */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal suspend fun release() = withContext(context = Dispatcher.IO) {
        stopServices()
        mutex.withLock {
            Dependency.getAll().forEach { it.stop() }
            Dependency.clearAll()
            appGraph.peek()?.let { graph ->
                graph.stop()
                graph.sqlDriver.close()
            }
            appGraph = LazyData { createDependency() }
        }
    }

    /**
     * Fills the [TranslationCache] with the bundled translations, and starts the application whenever this running instance owns the database, and releases it whenever another instance does.
     * If the application was already started, this is a no-op.
     */
    fun start() {
        if (ownershipJob?.isActive == true) return
        ownershipJob = scope.launch(context = Dispatcher.Default) {
            launch(context = Dispatcher.IO) { prepopulateTranslations() }
            launch { RequiredUpdate.flow.collect { updateState() } }
            DatabaseOwnership.owned.collect { owned ->
                updateState()
                when (owned) {
                    true -> startServices()
                    false -> release()
                    null -> Unit
                }
            }
        }
    }

    /** Starts all application services. */
    private fun startServices() {
        if (!mutex.tryLock()) return
        try {
            app; telemetry
            startAppJob()
        } finally {
            mutex.unlock()
        }
    }

    /**
     * Fills the [TranslationCache] with the bundled translations in the language saved in the device file, else the device language, or in [DEFAULT_LANGUAGE] when the bundle has none in it.
     * A cache already holding translations is kept.
     */
    private suspend fun prepopulateTranslations() {
        val translations = loadResource(json = JsonResource.Translations)
            ?.let { decodeTranslations(value = it) }
            .orEmpty()
        val languageIso = CoreFile.deviceInfo.cache().value.orEmpty()[DeviceInfoFile.Key.LANGUAGE] ?: getDeviceLanguage()
        val translationMap = translations.filter { it.languageIso == languageIso }
            .ifEmpty { translations.filter { it.languageIso == DEFAULT_LANGUAGE } }
            .associate { it.key to it.value }
        TranslationCache.set { cache -> cache.ifEmpty { translationMap } }
    }

    /** Takes the database from the other running instance, so the app runs in this one. */
    fun takeOwnership() = DatabaseOwnership.take()

    /**
     * Suspends until the dependencies are fully initialized and [state] left [State.LOADING], or reaches the timeout.
     *
     * @param timeout the time to wait until the graph is initialized.
     * @return true if the graph was initialized in time, false otherwise.
     */
    suspend fun await(timeout: Duration = 15.seconds): Boolean =
        withTimeoutOrNull(timeout = timeout) {
            val dependency = dependency.filterNotNull().first()
            val account = dependency.userGraph.useCases.authenticationUseCases.observeCurrentAccount().firstOrNull()
            if (account != null) userDependency.filterNotNull().first()
            state.first { it != State.LOADING }
        } != null

    /**
     * Start app job.
     * If the job is already running, this is a no-op.
     */
    private fun startAppJob() {
        if (appJob?.isActive != true) appJob = scope.launch(context = Dispatcher.IO) {
            _dependency.value?.stop()
            Telemetry.info(tag = TAG, message = "Development mode: $developmentMode")
            Telemetry.info(tag = TAG, message = "Platform: $platform")
            Telemetry.info(tag = TAG, message = "Setting app path: $appDataPath")
            Telemetry.info(tag = TAG, message = logFiles())
            Telemetry.info(tag = TAG, message = "Loading files")
            (files - AppFile.clientFlags - AppFile.clientConfigs).forEach { it.load() }
            Telemetry.info(tag = TAG, message = "Setting theme")
            val customTheme = AppFile.theme.cacheFlow.value ?: CustomTheme()
            ThemeCache.set { customTheme }
            Telemetry.info(tag = TAG, message = "Setting language")
            val language = CoreFile.deviceInfo.cacheFlow.value.orEmpty()[DeviceInfoFile.Key.LANGUAGE]
            Language.set { language }
            Telemetry.info(tag = TAG, message = "Setting NFC switch")
            AppFile.devicePreferences.nfc()
                .onEach { enabled -> NfcController.Switch.set { enabled } }
                .stateIn(scope = this)
            Telemetry.info(tag = TAG, message = "Setting device location switch")
            AppFile.devicePreferences.location()
                .onEach { enabled -> DeviceLocationProvider.Switch.set { enabled } }
                .stateIn(scope = this)
            Telemetry.info(tag = TAG, message = "Setting navigation order")
            AppFile.devicePreferences.navigationOrder()
                .onEach { order -> NavigationOrder.set { order } }
                .stateIn(scope = this)

            val graph = appGraph.get()
            Telemetry.info(tag = TAG, message = "Checking database schema")
            if (graph.sqlDriver.resetIfOutdated()) {
                Telemetry.info(tag = TAG, message = "Database recreated for a changed schema")
                listOf(AppFile.currentUser, AppFile.sync).forEach { it.reset() }
            }

            Telemetry.info(tag = TAG, message = "Starting dependencies")
            val dependency = graph.apply { start(); observeCurrentAccount(scope = this@launch) }
            Telemetry.info(tag = TAG, message = "Setting dependencies")
            _dependency.update { dependency }
            updateState()
        }
    }

    /**
     * Observes the current user's account, and sets [account] and the authenticated dependency accordingly.
     * The first account read, or the first read of none, sets [accountLoaded], which lets [state] leave [State.LOADING].
     * A current user whose account is disabled is signed out of this device and notified.
     *
     * @param scope The scope to collect on.
     */
    private fun Dependency.AppGraph.observeCurrentAccount(scope: CoroutineScope) {
        scope.launch(context = Dispatcher.IO) {
            Telemetry.info(tag = TAG, message = "Observing account")
            userGraph.useCases.authenticationUseCases.observeCurrentAccount().collect { account ->
                if (account?.deletedAt != null) {
                    Telemetry.info(tag = TAG, message = "Signing out user ${account.userUuid}, whose account is disabled")
                    userGraph.repositories.authenticationRepository.clearCurrentUser()
                    PushPayload.Notification(title = "notification_account", description = "login_account_disabled").show()
                    return@collect
                }
                val authenticatedDependency = account?.let { getUserDependency(account = it) }
                if (account != null) _account.update { account }
                if (authenticatedDependency === _userDependency.value) {
                    if (accountLoaded.compareAndSet(expect = false, update = true)) updateState()
                    return@collect
                }
                _userDependency.value?.stop()
                when (authenticatedDependency) {
                    null -> {
                        Telemetry.info(tag = TAG, message = "Clearing authenticated dependencies")
                        _userDependency.update { null }
                        _account.update { null }
                    }

                    else -> {
                        Telemetry.info(tag = TAG, message = "Initializing authenticated dependencies for user ${authenticatedDependency.userUuid}")
                        authenticatedDependency.start(scope = scope)
                        Telemetry.info(tag = TAG, message = "Setting authenticated dependencies for user ${authenticatedDependency.userUuid}")
                        _userDependency.update { authenticatedDependency }
                    }
                }
                accountLoaded.update { true }
                updateState()
            }
        }
    }

    /**
     * Sets [state] from the database ownership, the [RequiredUpdate], the current [dependency] and [userDependency] graphs and [accountLoaded], under [stateMutex].
     * The state stays [State.LOADING] until the current user's account was read, so a device with a logged in user never goes through [State.UNAUTHENTICATED] while starting.
     */
    private suspend fun updateState() = stateMutex.withLock {
        _state.value = when {
            DatabaseOwnership.owned.value == false -> State.INACTIVE
            RequiredUpdate.value != null -> State.UPDATE_REQUIRED
            _dependency.value == null || !accountLoaded.value -> State.LOADING
            _userDependency.value == null -> State.UNAUTHENTICATED
            else -> State.AUTHENTICATED
        }
    }

    /** Stops [Dependency.AppGraph] services. */
    private suspend fun Dependency.AppGraph.stop() {
        Telemetry.info(tag = TAG, message = "Stopping broadcast service")
        broadcastService.stop()
        Telemetry.info(tag = TAG, message = "Stopping payloads service")
        payloadService.stop()
        Telemetry.info(tag = TAG, message = "Stopping tags service")
        tagService.stop()
        Telemetry.info(tag = TAG, message = "Stopping translations service")
        translationService.stop()
        Telemetry.info(tag = TAG, message = "Stopping scheduler service")
        scheduler.stop()
        Telemetry.info(tag = TAG, message = "Stopping clock service")
        clockService.stop()
    }

    /** Starts [Dependency.AppGraph] services. */
    private suspend fun Dependency.AppGraph.start() {
        loadRemoteConfigs()
        Telemetry.info(tag = TAG, message = "Starting clock service")
        clockService.start()
        Telemetry.info(tag = TAG, message = "Starting scheduler service")
        scheduler.start()
        Telemetry.info(tag = TAG, message = "Starting translations service")
        translationService.start()
        Telemetry.info(tag = TAG, message = "Starting tags service")
        tagService.start()
        Telemetry.info(tag = TAG, message = "Starting payloads service")
        payloadService.start()
        Telemetry.info(tag = TAG, message = "Starting broadcast service")
        broadcastService.start()
    }

    /** Load feature flags and configs. */
    private suspend fun Dependency.AppGraph.loadRemoteConfigs() {
        Telemetry.info(tag = TAG, message = "Load remote configs")
        AppFile.clientFlags.load()?.run { ClientFlags.set { this } }
        AppFile.clientConfigs.load()?.run { ClientConfigs.set { this } }
        Telemetry.info(tag = TAG, message = "Feature Flags: ${ClientFlags.value}")
        Telemetry.info(tag = TAG, message = "Configs: ${ClientConfigs.value}")
        userGraph.repositories.configRepository.syncFeatureFlags()
        userGraph.repositories.configRepository.syncConfigs()
        userGraph.repositories.configRepository.syncServerFeatureFlags()
        userGraph.repositories.configRepository.syncServerConfigs()
    }

    /** Stops [Dependency.UserGraph] services. */
    private suspend fun Dependency.UserGraph.stop() {
        syncJob?.cancelAndJoin()
        syncJob = null
        Telemetry.info(tag = TAG, message = "Stopping push service for user $userUuid")
        pushService.stop()
    }

    /**
     * Starts [Dependency.UserGraph] services.
     * The sync is requested for every entity at the start and each time the account's permissions change, and for the entities whose client feature flag turns on.
     *
     * @param scope The scope to collect on.
     */
    private fun Dependency.UserGraph.start(scope: CoroutineScope) {
        syncJob = scope.launch(context = Dispatcher.IO) {
            var previous: ClientFlags? = null
            var previousPermissions: Map<*, *>? = null
            combine(
                flow = ClientFlags.flow,
                flow2 = account.map { it.permissions }.distinctUntilChanged()
            ) { flags, permissions -> flags to permissions }.collect { [flags, permissions] ->
                if (permissions != previousPermissions) previous = null
                sync(flags = flags, previous = previous)
                previous = flags
                previousPermissions = permissions
            }
        }
        Telemetry.info(tag = TAG, message = "Starting push service for user $userUuid")
        pushService.start()
    }

    /**
     * Requests the sync of each entity whose client feature flag turned on.
     *
     * @param flags The current client feature flags.
     * @param previous The client feature flags of the last request, or `null` on the first one.
     */
    internal suspend fun Dependency.UserGraph.sync(flags: ClientFlags = ClientFlags.value, previous: ClientFlags? = null) {
        Telemetry.info(tag = TAG, message = "Requesting sync for user $userUuid")
        if (previous == null) {
            repositories.userRepository.syncUsers()
            repositories.accountRepository.syncAccounts()
            repositories.roleRepository.syncRoles()
        }
        if (flags.notifications && previous?.notifications != true) repositories.pushRepository.syncNotificationPreferences()
        if (flags.registries && previous?.registries != true) repositories.registryRepository.syncRegistries()
        if (flags.tasks && previous?.tasks != true) repositories.taskRepository.syncTasks()
        if (flags.files && previous?.files != true) repositories.fileRepository.syncFiles()
        if (flags.timePunches && previous?.timePunches != true) repositories.timePunchRepository.syncTimePunches()
        if (flags.deviceLocations && previous?.deviceLocations != true) repositories.deviceLocationRepository.syncDeviceLocations()
        if (flags.registeredCodes && previous?.registeredCodes != true) repositories.registeredCodeRepository.syncRegisteredCodes()
        if (flags.buildings && previous?.buildings != true) repositories.buildingRepository.syncBuildings()
        if (flags.equipments && previous?.equipments != true) repositories.equipmentRepository.syncEquipments()
        if (flags.buildingEquipments && previous?.buildingEquipments != true) repositories.buildingEquipmentRepository.syncBuildingEquipments()
        if (flags.materials && previous?.materials != true) repositories.materialRepository.syncMaterials()
        if (flags.buildingMaterials && previous?.buildingMaterials != true) repositories.buildingMaterialRepository.syncBuildingMaterials()
        if (flags.buildingUsers && previous?.buildingUsers != true) repositories.buildingUserRepository.syncBuildingUsers()
        if (flags.equipmentUsers && previous?.equipmentUsers != true) repositories.equipmentUserRepository.syncEquipmentUsers()
    }

    /** Register lifecycles of services. */
    @Composable
    fun RegisterLifecycles() {
        val dependency by dependency.collectAsState()
        val userDependency by userDependency.collectAsState()

        val broadcastService = dependency?.broadcastService
        val pushService = userDependency?.pushService

        RegisterBroadcastLifecycle(broadcastService = broadcastService)
        RegisterPushLifecycle(pushService = pushService)
    }

    /**
     * Creates the [Dependency.AppGraph] graph, using No-Op implementations if platform engines fail to initialize.
     *
     * @param sqlDriverFactory Creates the platform [SqlDriver].
     * @param httpEngineFactory Creates the platform [HttpClientEngine].
     * @return The populated [Dependency.AppGraph] instance.
     */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal suspend fun createDependency(
        sqlDriverFactory: suspend () -> SqlDriver = { createSqlDriver(name = DATABASE_FILE, schema = AppDatabase.Schema) },
        httpEngineFactory: () -> HttpClientEngine = { createHttpEngine() },
    ): Dependency.AppGraph {
        Telemetry.info(tag = TAG, message = "Creating dependencies")
        val sqlDriver = runSuspendCatching {
            sqlDriverFactory().also { Telemetry.info(tag = TAG, message = "Sql Driver created") }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to create the Sql Driver", throwable = it)
        }.getOrDefault(defaultValue = NoOpSqlDriver)

        val httpEngine = runCatching {
            httpEngineFactory().also { Telemetry.info(tag = TAG, message = "Http Engine created") }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to create the Http Engine", throwable = it)
        }.getOrDefault(defaultValue = NoOpHttpClientEngine)

        return Dependency.AppGraph(
            sqlDriver = sqlDriver,
            httpClientEngine = httpEngine,
        ).also { Telemetry.info(tag = TAG, message = "Dependency Index complete") }
    }
}
