package com.app.builder.test

import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.time.Duration
import kotlin.time.Duration.Companion.seconds
import kotlin.time.Instant
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeout
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import io.ktor.client.HttpClient
import io.ktor.client.plugins.auth.Auth
import io.ktor.client.plugins.auth.providers.BearerTokens
import io.ktor.client.plugins.auth.providers.bearer
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.sse.SSE
import io.ktor.client.plugins.websocket.WebSockets
import io.ktor.serialization.kotlinx.json.json
import io.ktor.server.testing.ApplicationTestBuilder
import com.app.builder.Dependency
import com.app.builder.core.flow.LazyData
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.DatabaseFactory
import com.app.builder.data.database.create
import com.app.builder.data.database.reset
import com.app.builder.data.http.Header
import com.app.builder.data.http.installHttpPlugins
import com.app.builder.data.serializer.decodeFromJson
import com.app.builder.data.serializer.encodeToJson
import com.app.builder.data.signal.LocalSignal
import com.app.builder.domain.Authentication
import com.app.builder.domain.BearerToken
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.RegistrationForm
import com.app.builder.domain.Registry
import com.app.builder.domain.file.FakeFileStorage
import com.app.builder.domain.push.NoOpFcmService
import com.app.builder.domain.route.installRouting
import com.app.builder.domain.usecase.Outcome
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
        dependency.get().database.reset()
        dependency.get().database.create()
        adminBearerToken = seedUser(registrationForm = FakeData.adminRegistrationForm).bearer
        bearerToken = seedUser(registrationForm = FakeData.registrationForm).bearer
    }

    override suspend fun afterTest() {
        dependency.get().database.reset()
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

    /**
     * Builds a registration form for a new user, based on [FakeData.user] and [FakeData.account] with a fresh uuid.
     *
     * @param username The login username of the new account.
     * @param permissions The permissions granted to the new account.
     * @return The [RegistrationForm] of the new user.
     */
    protected fun registrationForm(username: String, permissions: Map<EntityType, Permission>): RegistrationForm {
        val user = FakeData.user.copy(uuid = uuid())
        return RegistrationForm(
            user = user,
            account = FakeData.account.copy(userUuid = user.uuid, username = username, permissions = permissions),
            password = FakeData.credentials.password
        )
    }

    /**
     * Builds the headers a request needs to be recorded in the registry.
     *
     * @return The registry headers of a new request.
     */
    protected fun registryHeaders(): Map<Header, String> = mapOf(
        Header.RequestUuid to uuid().toString(),
        Header.RequestUtc to now().toString(),
        Header.RequestSentUtc to now().toString(),
        Header.AppVersion to "1.0.0",
        Header.Os to "android",
        Header.OsVersion to "14",
        Header.Brand to "Google",
        Header.Model to "Pixel 8",
        Header.DeviceUuid to uuid().toString()
    )

    /**
     * Gets every recorded registry.
     *
     * @return The list of [Registry].
     */
    protected suspend fun registries(): List<Registry> = dependency.get().useCases.registryUseCases
        .getRegistries(lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = Int.MAX_VALUE)
        .successData()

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
     *
     * @param token The authentication token.
     * @return The created HTTP client.
     */
    protected fun ApplicationTestBuilder.createClient(token: String?): HttpClient = createClient {
        install(plugin = ContentNegotiation) { json() }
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
     * Suspends until [condition] holds, failing after [timeout].
     *
     * @param timeout The maximum time to wait.
     * @param condition The condition to await.
     */
    protected suspend fun awaitUntil(timeout: Duration = 5.seconds, condition: suspend () -> Boolean) {
        withTimeout(timeout = timeout) { while (!condition()) delay(timeMillis = 10) }
    }

    /**
     * Asserts that this outcome succeeded and unwraps it.
     *
     * @receiver The outcome of a use case.
     * @return The data of the successful outcome.
     */
    protected fun <T> Outcome<T>.successData(): T = assertIs<Outcome.Success<T>>(value = this).data

    /**
     * Asserts that this login succeeded and unwraps it.
     *
     * @receiver The outcome of a login.
     * @return The authentication of the successful login.
     */
    protected fun LoginOutcome.authentication(): Authentication = assertIs<LoginOutcome.Success>(value = this).authentication

    /**
     * Copies this value without the `receivedAt` the server stamps on every stored row, at any depth.
     *
     * @return This value with every `receivedAt` removed.
     */
    protected inline fun <reified T> T.unstamped(): T {
        val element = assertNotNull(actual = encodeToJson(value = this), message = "Unable to encode $this")
        return assertNotNull(actual = decodeFromJson<T>(value = element.withoutReceivedAt()), message = "Unable to decode $element")
    }

    /**
     * Removes every `receivedAt` from this JSON element, at any depth.
     *
     * @return This element without `receivedAt`.
     */
    @PublishedApi
    internal fun JsonElement.withoutReceivedAt(): JsonElement = when (this) {
        is JsonObject -> JsonObject(content = filterKeys { it != "receivedAt" }.mapValues { it.value.withoutReceivedAt() })
        is JsonArray -> JsonArray(content = map { it.withoutReceivedAt() })
        else -> this
    }
}
