package com.app.builder.domain.gateway.registeredcode

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.locale.now
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registeredcode.RegisteredCodeCheck
import com.app.builder.domain.registeredcode.check
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.deleteStaleRows
import com.app.builder.domain.scheduler.mergePage
import com.app.builder.domain.scheduler.postItem
import com.app.builder.domain.scheduler.queueGet
import com.app.builder.domain.scheduler.syncCollection
import com.app.builder.domain.scheduler.syncItem
import database.AppDatabase

/**
 * Gateway implementation for RegisteredCode Use Cases and Repository.
 * Every account can read the registered codes.
 * Writing one needs the permission of its type of code ([PermissionAction.USE] on [PermissionType.NFC] for an NFC code), and also [PermissionAction.EDIT] on [PermissionType.ACCOUNT] when the code logs in to an account.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for registered code data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class RegisteredCodeGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): RegisteredCodeUseCases, RegisteredCodeRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the registered codes table. */
    private val registeredCodeDao = database.registeredCodeQueries

    override fun observeRegisteredCode(type: RegisteredCode.Type, identifier: String): Flow<RegisteredCode?> =
        registeredCodeDao.getRegisteredCodesByIdentifier(type = type, identifier = identifier)
            .asFlow { it.toRegisteredCode() }
            .map { registeredCodes -> registeredCodes.maxByOrNull { it.modifiedAt } }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe registered code", throwable = it)
                emit(value = null)
            }

    override suspend fun registerCode(registeredCode: RegisteredCode) = withContext(context = Dispatcher.IO) {
        if (registeredCode.identifier.isBlank() || registeredCode.deletedAt != null) return@withContext
        validateWrite(registeredCode = registeredCode)?.let { return@withContext }

        val now = now()
        database.safeTransaction {
            registeredCodeDao.getRegisteredCodesByIdentifier(type = registeredCode.type, identifier = registeredCode.identifier)
                .awaitAsList()
                .filter { it.uuid != registeredCode.uuid }
                .forEach { registeredCodeDao.upsertRegisteredCode(RegisteredCode = it.copy(modifiedAt = now, deletedAt = now)) }
            upsertRegisteredCodeInDatabase(registeredCode = registeredCode)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to register code", throwable = it)
        }
        queuePost(registeredCode = registeredCode)
    }

    override suspend fun checkCode(
        type: RegisteredCode.Type,
        identifier: String?,
        instruction: RegisteredCode.Instruction,
        entityType: EntityType,
        entityUuid: Uuid?,
        latitude: Double?,
        longitude: Double?
    ): RegisteredCodeCheck = withContext(context = Dispatcher.IO) {
        if (!ClientFlags.value.registeredCodes) return@withContext RegisteredCodeCheck.PASSED
        database.safeTransaction {
            registeredCodeDao.getRegisteredCodesByInstruction(instruction = instruction, entityType = entityType, entityUuid = entityUuid)
                .awaitAsList()
                .map { it.toRegisteredCode() }
                .check(type = type, identifier = identifier, latitude = latitude, longitude = longitude, radius = ServerConfigs.value.registeredCodeRadius)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to check code", throwable = it)
            RegisteredCodeCheck.UNREGISTERED
        }
    }

    override suspend fun unregisterCode(type: RegisteredCode.Type, identifier: String) = withContext(context = Dispatcher.IO) {
        val now = now()
        val registeredCodes = registeredCodeDao.getRegisteredCodesByIdentifier(type = type, identifier = identifier)
            .awaitAsList()
            .map { it.toRegisteredCode().copy(modifiedAt = now, deletedAt = now) }
            .filter { validateWrite(registeredCode = it) == null }

        database.safeTransaction {
            registeredCodes.forEach { upsertRegisteredCodeInDatabase(registeredCode = it) }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to unregister code", throwable = it)
        }
        registeredCodes.forEach { queuePost(registeredCode = it) }
    }

    override suspend fun syncRegisteredCodes() = withContext(context = Dispatcher.IO) {
        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.REGISTERED_CODE)
    }

    override suspend fun syncRegisteredCode(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.REGISTERED_CODE, entityUuid = uuid)
    }

    override suspend fun executeSyncRegisteredCodes(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.syncCollection<RegisteredCode>(
            tag = TAG,
            name = "registered codes",
            job = job,
            database = database,
            url = URL.RegisteredCodes,
            lastSyncKey = SyncFile.Key.REGISTERED_CODES_LAST_SYNC_UTC,
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncRegisteredCodesInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.REGISTERED_CODE,
                    receivedUuids = receivedUuids,
                    getDeleted = { registeredCodeDao.getDeletedRegisteredCodes().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = { registeredCodeDao.getRegisteredCodeUuids().awaitAsList() },
                    delete = { registeredCodeDao.deleteRegisteredCodesByUuids(registeredCodeUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncRegisteredCode(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.syncItem<RegisteredCode>(
            tag = TAG,
            name = "registered code",
            job = job,
            database = database,
            url = URL.RegisteredCodes,
            save = { syncRegisteredCodesInDatabase(registeredCodes = listOf(it)) }
        )
    }

    override suspend fun executeUpsertRegisteredCode(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.postItem<RegisteredCode>(
            tag = TAG,
            name = "registered code",
            job = job,
            database = database,
            url = URL.RegisteredCodes,
            validate = { validateWrite(registeredCode = it) },
            save = { syncRegisteredCodesInDatabase(registeredCodes = listOf(it)) }
        )
    }

    /**
     * Checks that the account can write a registered code. It needs the permission of its type of code ([PermissionAction.USE] on [PermissionType.NFC] for an NFC code), and also [PermissionAction.EDIT] on [PermissionType.ACCOUNT] when the code logs in to an account.
     *
     * @param registeredCode The registered code to write.
     * @return `null` when the account can write it, the failure otherwise.
     */
    private fun validateWrite(registeredCode: RegisteredCode): Throwable? {
        val permissions = setOfNotNull(
            when (registeredCode.type) {
                RegisteredCode.Type.NFC -> PermissionType.NFC to PermissionAction.USE
            },
            (PermissionType.ACCOUNT to PermissionAction.EDIT).takeIf { registeredCode.login }
        )
        return permissions.firstNotNullOfOrNull { [permissionType, action] -> account.validatePermission(tag = TAG, permissionType = permissionType, action = action) }
    }

    /**
     * Queues the delivery of a registered code to the server.
     *
     * @param registeredCode The registered code to deliver.
     */
    private suspend fun queuePost(registeredCode: RegisteredCode) = scheduler.queue(
        job = Job(
            userUuid = account.userUuid,
            entityUuid = registeredCode.uuid,
            entityType = EntityType.REGISTERED_CODE,
            type = Job.Type.POST,
            payload = encode(value = registeredCode)
        )
    )

    /**
     * Saves the registered codes that have no local row, or that are not older than it.
     *
     * @param registeredCodes The registered codes to save.
     */
    private suspend fun syncRegisteredCodesInDatabase(registeredCodes: List<RegisteredCode>) = mergePage(
        items = registeredCodes,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> registeredCodeDao.getRegisteredCodesByUuids(registeredCodeUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertRegisteredCodeInDatabase(registeredCode = it) }
    )

    /**
     * Inserts or updates a registered code in the local database.
     *
     * @param registeredCode The [RegisteredCode] domain model containing the details to save.
     * @return `true` if the registered code was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertRegisteredCodeInDatabase(registeredCode: RegisteredCode): Boolean =
        registeredCodeDao.upsertRegisteredCode(RegisteredCode = registeredCode.toRegisteredCodeSchema()) > 0

    companion object {
        private const val TAG = "RegisteredCodeGateway"
    }
}
