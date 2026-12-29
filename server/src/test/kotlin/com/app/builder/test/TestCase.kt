package com.app.builder.test

import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import io.ktor.client.HttpClient
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import com.app.builder.Dependency
import com.app.builder.core.coroutine.LazyData
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.DatabaseFactory
import com.app.builder.data.database.create
import com.app.builder.data.database.reset
import com.app.builder.data.http.Header
import com.app.builder.data.http.installHttpPlugins
import com.app.builder.data.signal.LocalSignal
import com.app.builder.domain.authentication.Authentication
import com.app.builder.domain.authentication.BearerToken
import com.app.builder.domain.authentication.RegistrationForm
import com.app.builder.domain.file.FakeFileStorage
import com.app.builder.domain.push.NoOpFcmService
import com.app.builder.domain.route.installRouting
import com.app.builder.domain.usecase.authentication.LoginOutcome
import com.app.builder.domain.usecase.authentication.RegisterOutcome

/** Abstract class for defining test cases. It provides a hermetic testing environment. */
abstract class TestCase: SharedTestCase() {

    /** In memory database. */
    protected val database: LazyData<R2dbcDatabase> = LazyData { DatabaseFactory.create(connectionFactory = DatabaseFactory.getInMemoryConnectionFactory()) }
    /** In process pub/sub bus, signaling within this server instance only. */
    protected val instanceSignal: LocalSignal = LocalSignal()
    /** Push notification service, which sends nothing. */
    protected val fcmService: NoOpFcmService = NoOpFcmService
    /** File storage, holding file contents in memory. */
    protected val fileStorage: FakeFileStorage = FakeFileStorage()

    /** Dependency index for test cases with in memory database and fake or no-op services. */
    protected val dependency: LazyData<Dependency> = LazyData {
        Dependency(
            database = database.get(),
            instanceSignal = instanceSignal,
            fcmService = fcmService,
            fileStorage = fileStorage
        )
    }

    /** Admin bearer token for test cases. */
    protected lateinit var adminBearerToken: BearerToken
    /** User bearer token for test cases. */
    protected lateinit var bearerToken: BearerToken

    override suspend fun beforeTest() {
        database.get().reset()
        database.get().create()
        adminBearerToken = seedUser(registrationForm = FakeData.adminRegistrationForm).bearer
        bearerToken = seedUser(registrationForm = FakeData.registrationForm).bearer
    }

    override suspend fun afterTest() {
        database.get().reset()
    }

    /**
     * Seeds a user and its account, then logs in with the account to open a session.
     *
     * @param registrationForm The registration form to use.
     * @return The [Authentication] of the seeded user.
     */
    protected suspend fun seedUser(registrationForm: RegistrationForm): Authentication {
        val authenticationUseCases = dependency.get().useCases.authenticationUseCases
        require(value = authenticationUseCases.register(registrationForm = registrationForm) == RegisterOutcome.Success) { "Unable to seed the user account." }
        val login = authenticationUseCases.login(credentials = registrationForm.credentials)
        require(value = login is LoginOutcome.Success) { "Unable to log in the seeded user account." }
        return login.authentication
    }

    /** Installs HTTP plugins and routing, and starts the broadcast and push service. */
    protected fun ApplicationTestBuilder.installRouting() {
        application {
            val dependency = dependency.get()
            installHttpPlugins()
            installRouting(dependency = dependency)
        }
    }

    /**
     * Creates an HTTP client. Installs the ContentNegotiation, SSE and WebSockets plugins. If the [token] is not null, it also installs the Authentication plugin.
     * Unless [registryHeaders] is false, every request carries the registry headers it does not set itself, with a new request UUID each time.
     *
     * @param token The authentication token.
     * @param registryHeaders Whether requests carry the registry headers.
     * @return The created HTTP client.
     */
    protected fun ApplicationTestBuilder.createClient(token: String?, registryHeaders: Boolean = true): HttpClient = createClient {
        install(plugin = ContentNegotiation) { json() }
        if (registryHeaders) install(plugin = createClientPlugin(name = "RegistryHeaders") {
            onRequest { request, _ ->
                registryHeaders().forEach { [key, value] -> if (!request.headers.contains(name = key.header)) request.headers.append(name = key.header, value = value) }
            }
        })
        install(plugin = SSE)
        install(plugin = WebSockets)
        token?.let {
            install(plugin = Auth) {
                bearer {
                    loadTokens { BearerTokens(accessToken = it, refreshToken = "") }
                    sendWithoutRequest { true }
                }
            }
        }
    }

    /**
     * Builds the registry headers of a new request.
     *
     * @return The registry headers, with a new request UUID.
     */
    protected fun registryHeaders(): Map<Header, String> = mapOf(
        Header.RequestUuid to uuid().toString(),
        Header.RequestUtc to now().toString(),
        Header.RequestSentUtc to now().toString(),
        Header.AppVersion to "1.0.0",
        Header.AppVersionNumber to "1",
        Header.Os to "android",
        Header.OsVersion to "14",
        Header.Brand to "Google",
        Header.Model to "Pixel 8",
        Header.DeviceUuid to uuid().toString()
    )

    /**
     * Suspends until [condition] holds, failing after [timeout].
     *
     * @param timeout The maximum time to wait.
     * @param condition The condition to await.
     */
    protected suspend fun awaitUntil(timeout: Duration = 5.seconds, condition: suspend () -> Boolean) {
        withTimeout(timeout = timeout) { while (!condition()) delay(timeMillis = 10) }
    }
}
