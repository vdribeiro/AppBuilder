package com.app.builder.domain.gateway.timepunch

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
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.TimePunchSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validateAnyPermission
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.gateway.account.validateWrite
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.deleteStaleRows
import com.app.builder.domain.scheduler.mergePage
import com.app.builder.domain.scheduler.postItem
import com.app.builder.domain.scheduler.queueGet
import com.app.builder.domain.scheduler.syncCollection
import com.app.builder.domain.scheduler.syncItem
import com.app.builder.domain.timepunch.TimePunch
import database.AppDatabase

/**
 * Gateway implementation for TimePunch Use Cases and Repository.
 * An account reads the time punches of every user when [PermissionAction.READ] is granted in [PermissionScope.ALL], only its own when it is granted in [PermissionScope.MINE], and none otherwise.
 * Creating, editing and deleting follow the same rule: an action granted in [PermissionScope.ALL] applies to the time punches of every user, and one granted in [PermissionScope.MINE] only to the account's own.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for time punch data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class TimePunchGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): TimePunchUseCases, TimePunchRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the time punches table. */
    private val timePunchDao = database.timePunchQueries

    /** Whether the account can read the time punches of every user, rather than only its own. */
    private val canReadTimePunches get() = account.hasPermission(permissionType = PermissionType.TIME_PUNCH, action = PermissionAction.READ)

    /** Whether the account can read its own time punches. */
    private val canReadOwnTimePunches get() = account.hasPermission(permissionType = PermissionType.TIME_PUNCH, action = PermissionAction.READ, scope = PermissionScope.MINE)

    override fun observeTimePunches(): Flow<List<TimePunch>> = currentAccount.flatMapPermissions {
        if (!canReadOwnTimePunches) return@flatMapPermissions flowOf(value = emptyList())
        val query = when {
            canReadTimePunches -> timePunchDao.getTimePunches(mapper = ::TimePunchSchema)
            else -> timePunchDao.getTimePunchesOfUser(userUuid = account.userUuid, mapper = ::TimePunchSchema)
        }

        return@flatMapPermissions query
            .asFlow { it.toTimePunch() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.TIME_PUNCH) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe time punches", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeTimePunch(uuid: Uuid): Flow<TimePunch?> = currentAccount.flatMapPermissions {
        if (!canReadOwnTimePunches) return@flatMapPermissions flowOf(value = null)

        return@flatMapPermissions timePunchDao.getTimePunch(timePunchUuid = uuid)
            .asFlow { it.toTimePunch() }
            .map { timePunches -> timePunches.firstOrNull()?.takeIf { canReadTimePunches || it.userUuid == account.userUuid } }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe time punch", throwable = it)
                emit(value = null)
            }
    }

    override suspend fun upsertTimePunch(timePunch: TimePunch) = withContext(context = Dispatcher.IO) {
        val stored = timePunchDao.getTimePunch(timePunchUuid = timePunch.uuid).awaitAsOneOrNull()
        val mine = timePunch.userUuid == account.userUuid && (stored == null || stored.userUuid == account.userUuid)
        account.validateWrite(tag = TAG, permissionType = PermissionType.TIME_PUNCH, stored = stored != null, deleted = timePunch.deletedAt != null, storedDeleted = stored?.deletedAt != null, mine = mine)?.let { return@withContext }

        database.safeTransaction {
            upsertTimePunchInDatabase(timePunch = timePunch)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert time punch", throwable = it)
        }
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = timePunch.uuid,
            entityType = EntityType.TIME_PUNCH,
            type = Job.Type.POST,
            payload = encode(value = timePunch)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncTimePunches() = withContext(context = Dispatcher.IO) {
        if (!canReadOwnTimePunches) return@withContext

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.TIME_PUNCH)
    }

    override suspend fun syncTimePunch(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        if (!canReadOwnTimePunches) return@withContext

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.TIME_PUNCH, entityUuid = uuid)
    }

    override suspend fun executeSyncTimePunches(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.TIME_PUNCH, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<TimePunch>(
            tag = TAG,
            name = "time punches",
            job = job,
            database = database,
            url = URL.TimePunches,
            lastSyncKey = if (canReadTimePunches) SyncFile.Key.TIME_PUNCHES_LAST_SYNC_UTC else SyncFile.Key.OWN_TIME_PUNCHES_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeUnless { canReadTimePunches },
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncTimePunchesInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.TIME_PUNCH,
                    receivedUuids = receivedUuids,
                    getDeleted = { timePunchDao.getDeletedTimePunches().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = {
                        when {
                            canReadTimePunches -> timePunchDao.getTimePunchUuids().awaitAsList()
                            else -> timePunchDao.getTimePunchUuidsOfUser(userUuid = account.userUuid).awaitAsList()
                        }
                    },
                    delete = { timePunchDao.deleteTimePunchesByUuids(timePunchUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncTimePunch(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.TIME_PUNCH, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<TimePunch>(
            tag = TAG,
            name = "time punch",
            job = job,
            database = database,
            url = URL.TimePunches,
            save = { syncTimePunchesInDatabase(timePunches = listOf(it)) }
        )
    }

    override suspend fun executeUpsertTimePunch(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validateAnyPermission(tag = TAG, permissionType = PermissionType.TIME_PUNCH)?.let { return@withContext it.toJobResult() }

        httpClient.postItem<TimePunch>(
            tag = TAG,
            name = "time punch",
            job = job,
            database = database,
            url = URL.TimePunches,
            save = { syncTimePunchesInDatabase(timePunches = listOf(it)) }
        )
    }

    /**
     * Saves the time punches that have no local row, or that are not older than it.
     *
     * @param timePunches The time punches to save.
     */
    private suspend fun syncTimePunchesInDatabase(timePunches: List<TimePunch>) = mergePage(
        items = timePunches,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> timePunchDao.getTimePunchesByUuids(timePunchUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertTimePunchInDatabase(timePunch = it) }
    )

    /**
     * Inserts or updates a time punch in the local database.
     *
     * @param timePunch The [TimePunch] domain model containing the details to save.
     * @return `true` if the time punch was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertTimePunchInDatabase(timePunch: TimePunch): Boolean =
        timePunchDao.upsertTimePunch(TimePunch = timePunch.toTimePunchSchema()) > 0

    companion object {
        private const val TAG = "TimePunchGateway"
    }
}
