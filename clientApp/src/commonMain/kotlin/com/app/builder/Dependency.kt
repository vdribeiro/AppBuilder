package com.app.builder

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import app.cash.sqldelight.db.SqlDriver
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.locale.now
import com.app.builder.data.database.DatabaseFactory
import com.app.builder.data.http.Configurations
import com.app.builder.data.http.HttpClientFactory
import com.app.builder.domain.account.Account
import com.app.builder.domain.clock.ClockManager
import com.app.builder.domain.clock.ClockService
import com.app.builder.domain.gateway.Gateways
import com.app.builder.domain.gateway.Repositories
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.authentication.toAccount
import com.app.builder.domain.gateway.authentication.toBearerTokens
import com.app.builder.domain.nfc.TagManager
import com.app.builder.domain.nfc.TagService
import com.app.builder.domain.push.BroadcastManager
import com.app.builder.domain.push.BroadcastService
import com.app.builder.domain.push.PayloadManager
import com.app.builder.domain.push.PayloadService
import com.app.builder.domain.push.PushManager
import com.app.builder.domain.push.PushService
import com.app.builder.domain.scheduler.JobFactory
import com.app.builder.domain.scheduler.JobProvider
import com.app.builder.domain.scheduler.JobScheduler
import com.app.builder.domain.scheduler.JobSchedulerStore
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.translation.TranslationManager
import com.app.builder.domain.translation.TranslationService
import database.AppDatabase

/** Collection of application wide dependency index and user dependency index. */
object Dependency {

    /**
     * Application dependency graph.
     *
     * @property sqlDriver The platform-specific SQL driver.
     * @property httpClientEngine The platform-specific HTTP client engine.
     */
    class AppGraph(
        val sqlDriver: SqlDriver,
        val httpClientEngine: HttpClientEngine,
    ) {
        /** The application database. */
        val database: AppDatabase = DatabaseFactory(
            driver = sqlDriver
        ).database

        /** A plain HTTP client. */
        val httpClient: HttpClient = HttpClientFactory(
            engine = httpClientEngine
        ).httpClient

        /** The clock service. */
        val clockService: ClockService = ClockManager(
            httpClient = httpClient
        )

        /** The factory to map background jobs to executables. */
        val jobFactory: JobFactory = JobProvider(
            appGraph = this
        )

        /** Scheduler to queue jobs. */
        val scheduler: Scheduler = JobScheduler(
            jobStore = JobSchedulerStore(database = database),
            jobFactory = jobFactory,
            clockService = clockService
        )

        /** Guest user graph. */
        val userGraph: UserGraph = UserGraph(
            account = guestAccount,
            dependency = this
        )

        /** Payload service. */
        val payloadService: PayloadService = PayloadManager(
            appGraph = this
        )

        /** Tag service. */
        val tagService: TagService = TagManager(
            appGraph = this
        )

        /** Broadcast service. */
        val broadcastService: BroadcastService = BroadcastManager(
            httpClient = httpClient,
        )

        /** Translation service. */
        val translationService: TranslationService = TranslationManager(
            translationStore = userGraph.repositories.translationRepository
        )
    }

    /**
     * User dependency graph.
     *
     * @param account The account of the user the graph is for, as it is when the graph is built.
     * @property dependency The [AppGraph] graph.
     */
    class UserGraph(
        account: Account,
        val dependency: AppGraph,
    ) {
        /** The UUID of the user the graph is for. */
        val userUuid: Uuid = account.userUuid

        /**  */
        /** Backing state of [account], replaced by [update]. */
        private val _account: MutableStateFlow<Account> = MutableStateFlow(value = account)
        /** The account of the user the graph is for, holding its latest permissions. */
        val account: StateFlow<Account> = _account.asStateFlow()

        /** HTTP client configured with bearer token handling. */
        val httpClient: HttpClient = HttpClientFactory(
            engine = dependency.httpClientEngine,
            configurations = Configurations(
                loadTokens = { repositories.authenticationRepository.getBearerToken(userUuid = userUuid)?.toBearerTokens() },
                refreshTokens = { oldTokens ->
                    val refreshToken = oldTokens?.refreshToken ?: return@Configurations null
                    repositories.authenticationRepository.refreshBearerToken(userUuid = userUuid, refreshToken = refreshToken)?.toBearerTokens()
                }
            )
        ).httpClient

        /** Gateways. */
        private val gateways = Gateways(
            currentAccount = this.account,
            database = dependency.database,
            plainHttpClient = dependency.httpClient,
            httpClient = httpClient,
            scheduler = dependency.scheduler,
            clockService = dependency.clockService
        )
        /** Use cases. */
        val useCases: UseCases = gateways
        /** Repositories. */
        val repositories: Repositories = gateways

        /** Push service. */
        val pushService: PushService = PushManager(
            userUuid = userUuid,
            httpClient = httpClient,
            sessionActive = repositories.authenticationRepository.observeSessionActive(userUuid = userUuid),
        )

        /**
         * Replaces [account] with a newer account of the same user, so the gateways apply its permissions.
         *
         * @param account The newer account, ignored when it is of another user.
         */
        internal fun update(account: Account) {
            if (account.userUuid == userUuid) _account.value = account
        }
    }

    /** The account of the default guest user, without any permission. */
    val guestAccount: Account by lazy {
        Account(
            userUuid = Uuid.NIL,
            modifiedAt = now(),
            deletedAt = null,
            username = "guest",
            permissions = emptyMap()
        )
    }

    /** Central cache preserving singleton references to initialized [UserGraph] nodes. */
    private val instanceMap = mutableMapOf<Uuid, UserGraph>()
    /** Mutex guarding concurrent factory allocation requests to ensure instance uniqueness. */
    private val instanceMutex = Mutex()

    /**
     * Retrieves or instantiates a unique, thread-safe [UserGraph] instance tied to the account's user.
     * A cached instance takes the given account as its current one, so a change to the account's permissions needs no new instance.
     *
     * @param account The account to tie the dependencies with.
     * @return A [UserGraph] instance.
     */
    suspend fun AppGraph.getUserDependency(account: Account): UserGraph = withContext(context = Dispatcher.Default) {
        instanceMutex.withLock {
            instanceMap[account.userUuid]
                ?.also { it.update(account = account) }
                ?: UserGraph(account = account, dependency = this@getUserDependency).also { instanceMap[account.userUuid] = it }
        }
    }

    /**
     * Resolves the [UserGraph] of the user with [userUuid].
     *
     * @param userUuid The UUID of the user, or `null` for the guest.
     * @return The guest [AppGraph.userGraph] for a `null` or guest UUID, the user's [UserGraph] if its account is stored, or `null` otherwise.
     */
    suspend fun AppGraph.getUserGraph(userUuid: Uuid?): UserGraph? = withContext(context = Dispatcher.IO) {
        if (userUuid == null || userUuid == guestAccount.userUuid) return@withContext userGraph
        val account = database.accountQueries.getAccount(userUuid = userUuid).awaitAsOneOrNull()?.toAccount() ?: return@withContext null
        getUserDependency(account = account)
    }

    /**
     * Returns all cached [UserGraph]s in a thread-safe manner.
     *
     * @return all [UserGraph]s.
     */
    suspend fun getAll(): List<UserGraph> = withContext(context = Dispatcher.Default) {
        instanceMutex.withLock {
            instanceMap.values.toList()
        }
    }

    /** Removes all cached [UserGraph]s, so the next [getUserDependency] call rebuilds them. */
    suspend fun clearAll() = withContext(context = Dispatcher.Default) {
        instanceMutex.withLock {
            instanceMap.clear()
        }
    }
}