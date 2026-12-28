package com.app.builder.domain.gateway.registry

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.asFlow
import com.app.builder.data.http.URL
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.syncCollection
import database.AppDatabase

/**
 * Gateway implementation for Registry Use Cases and Repository.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for registry data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class RegistryGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): RegistryUseCases, RegistryRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the registries table. */
    private val registryDao = database.registryQueries

    /** Whether the account can read users. */
    private val canReadUsers get() = account.hasPermission(permissionType = PermissionType.USER, action = PermissionAction.READ)

    /** Whether the account can read the registries of every user, rather than only its own. */
    private val canReadRegistries get() = account.hasPermission(permissionType = PermissionType.REGISTRY, action = PermissionAction.READ)

    /** Whether the account can read its own registries. */
    private val canReadOwnRegistries get() = account.hasPermission(permissionType = PermissionType.REGISTRY, action = PermissionAction.READ, scope = PermissionScope.MINE)

    override fun observeRegistries(): Flow<List<RegistryEntry>> = currentAccount.flatMapPermissions {
        if (!canReadOwnRegistries) return@flatMapPermissions flowOf(value = emptyList())
        val query = when {
            canReadRegistries -> registryDao.getRegistries(canReadUsers = canReadUsers, currentUserUuid = account.userUuid, mapper = ::toRegistryEntry)
            else -> registryDao.getRegistriesOfUser(userUuid = account.userUuid, mapper = ::toRegistryEntry)
        }

        return@flatMapPermissions query
            .asFlow { it }
            .onStart {
                val job = Job(
                    userUuid = account.userUuid,
                    entityType = EntityType.REGISTRY,
                    type = Job.Type.GET,
                )
                scheduler.queue(job = job)
            }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe registries", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeRegistry(uuid: Uuid): Flow<RegistryEntry?> = currentAccount.flatMapPermissions {
        if (!canReadOwnRegistries) return@flatMapPermissions flowOf(value = null)

        return@flatMapPermissions registryDao.getRegistry(canReadUsers = canReadUsers, currentUserUuid = account.userUuid, requestUuid = uuid, mapper = ::toRegistryEntry)
            .asFlow { it }
            .map { entries -> entries.firstOrNull()?.takeIf { canReadRegistries || it.registry.userUuid == account.userUuid } }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe registry", throwable = it)
                emit(value = null)
            }
    }

    override suspend fun syncRegistries() = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.REGISTRY, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }
        val job = Job(
            userUuid = account.userUuid,
            entityType = EntityType.REGISTRY,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun executeSyncRegistries(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.REGISTRY, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<Registry>(
            tag = TAG,
            name = "registries",
            job = job,
            database = database,
            url = URL.Registries,
            lastSyncKey = if (canReadRegistries) SyncFile.Key.REGISTRIES_LAST_SYNC_UTC else SyncFile.Key.OWN_REGISTRIES_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeUnless { canReadRegistries },
            uuidOf = { it.requestUuid },
            receivedAtOf = { it.receivedAt },
            savePage = { registries -> registries.forEach { upsertRegistryInDatabase(registry = it) } },
            deleteStale = {}
        )
    }

    /**
     * Inserts or updates a registry in the local database.
     *
     * @param registry The [Registry] domain model containing the details to save.
     * @return `true` if the registry record was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertRegistryInDatabase(registry: Registry): Boolean =
        registryDao.upsertRegistry(Registry = registry.toRegistrySchema()) > 0

    companion object {
        private const val TAG = "RegistryGateway"
    }
}
