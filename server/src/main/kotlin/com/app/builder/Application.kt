package com.app.builder

import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationStopping
import io.ktor.server.application.serverConfig
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.engine.EmbeddedServer
import io.ktor.server.engine.addShutdownHook
import io.ktor.server.engine.applicationEnvironment
import io.ktor.server.engine.connector
import io.ktor.server.netty.Netty
import androidx.annotation.VisibleForTesting
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.platform.Env
import com.app.builder.core.platform.Property
import com.app.builder.core.platform.platform
import com.app.builder.core.telemetry.SentryLogger
import com.app.builder.core.telemetry.ServerLogger
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.DatabaseFactory
import com.app.builder.data.database.DatabaseFactory.getInMemoryConnectionFactory
import com.app.builder.data.database.DatabaseFactory.getPostgresConnectionFactory
import com.app.builder.data.http.URL.Companion.DEV_PORT
import com.app.builder.data.http.installHttpPlugins
import com.app.builder.data.signal.LocalSignal
import com.app.builder.data.signal.PostgresSignal
import com.app.builder.domain.file.NoOpFileStorage
import com.app.builder.domain.push.FcmManager
import com.app.builder.domain.push.NoOpFcmService
import com.app.builder.domain.route.installRouting
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.ExcludeFromTesting
import com.google.auth.oauth2.GoogleCredentials
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.messaging.FirebaseMessaging
import io.r2dbc.postgresql.PostgresqlConnectionFactory

/**
 * Entry point of the server application.
 * Starts the server.
 */
@ExcludeFromTesting
fun main() {
    val port = Env.port ?: DEV_PORT
    val environment = applicationEnvironment {
        config = MapApplicationConfig(STARTUP_TIMEOUT_KEY to STARTUP_TIMEOUT.inWholeMilliseconds.toString())
    }
    val server = EmbeddedServer(
        rootConfig = serverConfig(environment = environment) { module(body = Application::module) },
        engineFactory = Netty
    ) { connector { this.port = port } }
    server.addShutdownHook { server.stop() }
    server.start(wait = true)
}

/**
 * Configures the application module.
 * Initializes the database, use case gateways, and installs required server plugins including routing.
 *
 * @receiver [Application] The application instance to configure.
 */
@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
internal suspend fun Application.module() = withContext(context = Dispatcher.IO) {
    setTelemetry()
    Telemetry.info(tag = TAG, message = "Server started")
    Telemetry.info(tag = TAG, message = "Development mode: ${Env.developmentMode}")
    Telemetry.info(tag = TAG, message = "Platform: $platform")
    Telemetry.info(tag = TAG, message = "Initializing dependencies")
    val dependency = createDependency()
    Telemetry.info(tag = TAG, message = "Installing HTTP plugins")
    installHttpPlugins()
    Telemetry.info(tag = TAG, message = "Setting routes")
    installRouting(dependency = dependency)

    dependency.start(scope = this@module)
    if (dependency.useCases.seedUseCases.seed() !is Outcome.Success) {
        dependency.stop()
        error(message = "Unable to seed the database")
    }

    stopOnShutdown(dependency = dependency)
}

/** Stops [Dependency] services once the underlying engine has closed its connectors and routing, as part of its own shutdown. */
private fun Application.stopOnShutdown(dependency: Dependency) {
    monitor.subscribe(definition = ApplicationStopping) {
        runBlocking { dependency.stop() }
    }
}

/** Stops [Dependency] services, giving up after [STOP_TIMEOUT]. */
private suspend fun Dependency.stop() {
    Telemetry.info(tag = TAG, message = "Stopping dependencies")
    val stopped = withTimeoutOrNull(timeout = STOP_TIMEOUT) {
        Telemetry.info(tag = TAG, message = "Stopping push service")
        pushService.stop()
        Telemetry.info(tag = TAG, message = "Stopping broadcast service")
        broadcastService.stop()
        Telemetry.info(tag = TAG, message = "Stopping user role cache")
        permissionService.stop()
    } != null
    if (!stopped) Telemetry.error(tag = TAG, message = "Timed out stopping dependencies after $STOP_TIMEOUT")
}

/**
 * Starts [Dependency] services.
 *
 * @param scope The scope to collect on.
 */
private suspend fun Dependency.start(scope: CoroutineScope) {
    Telemetry.info(tag = TAG, message = "Loading flags and configs")
    useCases.configUseCases.load()
    scope.launch { useCases.configUseCases.observe() }
    Telemetry.info(tag = TAG, message = "Server Feature Flags: ${ServerFlags.value}")
    Telemetry.info(tag = TAG, message = "Server Configs: ${ServerConfigs.value}")
    Telemetry.info(tag = TAG, message = "Client Feature Flags: ${ClientFlags.value}")
    Telemetry.info(tag = TAG, message = "Client Configs: ${ClientConfigs.value}")

    Telemetry.info(tag = TAG, message = "Starting user role cache")
    permissionService.start()
    Telemetry.info(tag = TAG, message = "Starting broadcast service")
    broadcastService.start()
    Telemetry.info(tag = TAG, message = "Starting push service")
    pushService.start()
    Telemetry.info(tag = TAG, message = "Starting tombstone purge")
    scope.launch { useCases.tombstoneUseCases.purgePeriodically() }
}

/** Sets the telemetry engines. */
private fun setTelemetry() {
    Telemetry.engines = buildList {
        add(element = ServerLogger)
        if (!Env.developmentMode && !Env.sentryDsn.isNullOrBlank()) {
            val sentryLogger = SentryLogger.init(
                options = SentryLogger.Options(
                    dsn = Env.sentryDsn,
                    release = "${Property.serverName}@${Property.serverVersion}"
                )
            )
            add(element = sentryLogger)
        }
    }
}

/**
 * Creates the [Dependency] graph.
 *
 * @return The populated [Dependency] instance.
 */
private suspend fun createDependency(): Dependency {
    val connectionFactory = runCatching {
        (if (Env.developmentMode) getInMemoryConnectionFactory() else getPostgresConnectionFactory()).also {
            Telemetry.info(tag = TAG, message = "Connection factory created")
        }
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to create the connection factory", throwable = it)
    }.getOrThrow()

    val database = runCatching {
        DatabaseFactory.create(connectionFactory = connectionFactory).also {
            Telemetry.info(tag = TAG, message = "Database created")
        }
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to create the database", throwable = it)
    }.getOrThrow()

    val instanceSignal = when {
        !Env.singleInstance && connectionFactory is PostgresqlConnectionFactory -> PostgresSignal(connectionFactory = connectionFactory)
        else -> LocalSignal()
    }.also { Telemetry.info(tag = TAG, message = "Instance Signal created") }

    val firebaseApp = runCatching {
        if (!Env.developmentMode) {
            FirebaseApp.getApps().firstOrNull() ?: FirebaseApp.initializeApp(
                FirebaseOptions.builder()
                    .setCredentials(GoogleCredentials.getApplicationDefault())
                    .setProjectId(Env.gcpProjectId)
                    .build()
            ).also { Telemetry.info(tag = TAG, message = "Firebase app initialized") }
        } else null
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to init the Firebase app", throwable = it)
    }.getOrNull()

    val fcmService = runCatching {
        if (firebaseApp != null) {
            FcmManager(firebaseMessaging = FirebaseMessaging.getInstance(firebaseApp)).also {
                Telemetry.info(tag = TAG, message = "Firebase Messaging service created")
            }
        } else NoOpFcmService.also {
            Telemetry.info(tag = TAG, message = "NoOp Firebase Messaging service created")
        }
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to initialize Firebase Manager, FCM push will be a no-op", throwable = it)
    }.getOrDefault(defaultValue = NoOpFcmService)

    val fileStorage = NoOpFileStorage
        .also { Telemetry.info(tag = TAG, message = "NoOp file storage created") }

    return Dependency(
        database = database,
        instanceSignal = instanceSignal,
        fcmService = fcmService,
        fileStorage = fileStorage,
    ).also { Telemetry.info(tag = TAG, message = "Dependency Index complete") }
}

private const val TAG = "Server"

private const val STARTUP_TIMEOUT_KEY = "ktor.application.startupTimeoutMillis"
private val STARTUP_TIMEOUT = 120.seconds
private val STOP_TIMEOUT = 15.seconds
