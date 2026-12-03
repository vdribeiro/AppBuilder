package com.app.builder.domain.gateway.equipment

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import app.cash.sqldelight.async.coroutines.awaitAsList
import app.cash.sqldelight.async.coroutines.awaitAsOneOrNull
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.locale.now
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.EquipmentSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.getPaginated
import com.app.builder.data.http.plugin.GoneException
import com.app.builder.data.http.post
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.Account
import com.app.builder.domain.EntityType
import com.app.builder.domain.Equipment
import com.app.builder.domain.Permission
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.toHeaderMap
import database.AppDatabase

/**
 * Gateway implementation for Equipment Use Cases and Repository.
 *
 * @property account The account of the current user.
 * @property database The SQLite database instance for equipment data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background equipments.
 */
class EquipmentGateway(
    private val account: Account,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): EquipmentUseCases, EquipmentRepository {

    /** Query interface for the equipments table. */
    private val equipmentDao = database.equipmentQueries

    override fun observeEquipments(): Flow<List<Equipment>> {
        account.validatePermission(tag = TAG, entityType = EntityType.EQUIPMENT, permission = Permission.READ)?.let { return emptyFlow() }

        return equipmentDao.getEquipments(mapper = ::EquipmentSchema)
            .asFlow { it.toEquipment() }
            .onStart {
                val job = Job(
                    userUuid = account.userUuid,
                    entityType = EntityType.EQUIPMENT,
                    type = Job.Type.GET,
                )
                scheduler.queue(job = job)
            }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe equipments", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeEquipment(uuid: Uuid): Flow<Equipment?> {
        account.validatePermission(tag = TAG, entityType = EntityType.EQUIPMENT, permission = Permission.READ)?.let { return emptyFlow() }

        return equipmentDao.getEquipment(equipmentUuid = uuid)
            .asFlow { it.toEquipment() }
            .map { it.firstOrNull() }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe equipment", throwable = it)
                emit(value = null)
            }
    }

    override suspend fun upsertEquipment(equipment: Equipment) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.EQUIPMENT, permission = Permission.WRITE)?.let { return@withContext }

        database.safeTransaction {
            upsertEquipmentInDatabase(equipment = equipment)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert equipment", throwable = it)
        }
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = equipment.uuid,
            entityType = EntityType.EQUIPMENT,
            type = Job.Type.POST,
            payload = encode(value = equipment)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncEquipments() = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.EQUIPMENT, permission = Permission.READ)?.let { return@withContext }

        val job = Job(
            userUuid = account.userUuid,
            entityType = EntityType.EQUIPMENT,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncEquipment(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.EQUIPMENT, permission = Permission.READ)?.let { return@withContext }

        val job = Job(
            userUuid = account.userUuid,
            entityUuid = uuid,
            entityType = EntityType.EQUIPMENT,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun executeSyncEquipments(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.EQUIPMENT, permission = Permission.READ)?.let { return@withContext it.toJobResult() }

        var latestReceivedAt: Instant? = null
        val sync = AppFile.Sync.cache().value.orEmpty()
        val lastSync = sync[AppFile.Sync.Key.EQUIPMENTS_LAST_SYNC_UTC]
        val receivedUuids = mutableSetOf<Uuid>()

        suspend fun fetchEquipments(lastSync: String?): HttpResult<Unit> = httpClient.getPaginated<Equipment>(
            request = HttpRequest(
                url = URL.Equipments,
                headerMap = job.toHeaderMap(),
                queryMap = buildMap { if (!lastSync.isNullOrBlank()) put(key = Query.LastSyncUtc, value = lastSync) }
            ),
            pageSize = ServerConfigs.value.pageSize,
            cursorOf = { it.receivedAt.toString() to it.uuid.toString() }
        ) { equipments ->
            latestReceivedAt = AppFile.Sync.latestReceivedAt(latest = latestReceivedAt, items = equipments) { it.receivedAt }
            receivedUuids += equipments.map { it.uuid }
            database.safeTransaction {
                syncEquipmentsInDatabase(equipments = equipments)
            }.fold(onSuccess = { HttpResult.Success(data = Unit) }, onFailure = { HttpResult.Error(error = it) })
        }

        val deltaResult = fetchEquipments(lastSync = lastSync)
        val fullSync = (deltaResult as? HttpResult.Error)?.error is GoneException
        if (fullSync) Telemetry.info(tag = TAG, message = "Watermark older than the tombstone retention, running a full sync of equipments")
        val result = if (fullSync) fetchEquipments(lastSync = null) else deltaResult

        when (result) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to sync equipments", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                database.safeTransaction { deleteStaleEquipmentsFromDatabase(receivedUuids = receivedUuids.takeIf { fullSync }) }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to delete stale equipments", throwable = it)
                    return@withContext it.toJobResult()
                }
                AppFile.Sync.saveWatermark(key = AppFile.Sync.Key.EQUIPMENTS_LAST_SYNC_UTC, latestReceivedAt = latestReceivedAt)
                Telemetry.info(tag = TAG, message = "Successfully fetched equipments")
                JobResult.Success
            }
        }
    }

    override suspend fun executeSyncEquipment(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.EQUIPMENT, permission = Permission.READ)?.let { return@withContext it.toJobResult() }

        val entityUuid = job.entityUuid ?: return@withContext Throwable(message = "Missing entity uuid").toJobResult()

        when (val result = httpClient.get<Equipment>(
            request = HttpRequest(
                url = URL.Equipments,
                headerMap = job.toHeaderMap()
            ),
            uuid = entityUuid
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to get remote equipment $entityUuid", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                database.safeTransaction {
                    syncEquipmentInDatabase(equipment = result.data)
                }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to sync equipment $entityUuid", throwable = it)
                    return@withContext it.toJobResult()
                }
                Telemetry.info(tag = TAG, message = "Successfully fetched equipment $entityUuid")
                JobResult.Success
            }
        }
    }

    override suspend fun executeUpsertEquipment(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, entityType = EntityType.EQUIPMENT, permission = Permission.WRITE)?.let { return@withContext it.toJobResult() }

        val equipment = job.payload?.let { decode<Equipment>(value = it) } ?: run {
            val throwable = Throwable(message = "Unable to decode equipment")
            Telemetry.error(tag = TAG, message = "Invalid equipment payload", throwable = throwable)
            return@withContext throwable.toJobResult()
        }

        when (val result = httpClient.post<Equipment, Equipment>(
            request = HttpRequest(
                url = URL.Equipments,
                headerMap = job.toHeaderMap(),
            ),
            body = equipment
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to post equipment", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                database.safeTransaction {
                    syncEquipmentInDatabase(equipment = result.data)
                }.onFailure {
                    Telemetry.error(tag = TAG, message = "Unable to sync equipment", throwable = it)
                    return@withContext it.toJobResult()
                }
                Telemetry.info(tag = TAG, message = "Successfully upserted equipment")
                JobResult.Success
            }
        }
    }

    /**
     * Synchronizes a single remote equipment with the local database.
     * This function performs a conflict-aware update by fetching the local equivalent of the equipment and comparing their `modifiedAt` timestamps.
     * The equipment is only saved to the database if it does not exist locally, or if the remote version is not older than the local one.
     *
     * @param equipment The remote [Equipment] domain model to evaluate and potentially save.
     */
    private suspend fun syncEquipmentInDatabase(equipment: Equipment) {
        val localEquipment = equipmentDao.getEquipment(equipmentUuid = equipment.uuid).awaitAsOneOrNull()
        if (localEquipment == null || equipment.modifiedAt >= localEquipment.modifiedAt) upsertEquipmentInDatabase(equipment = equipment)
    }

    /**
     * Synchronizes a batch of remote equipments with the local database.
     * This function performs an optimized, conflict-aware synchronization.
     * It first queries the local database in chunks to find existing equipments.
     * It then compares the `modifiedAt` timestamps in memory, keeping any remote equipment that is not older than its local counterpart.
     * Finally, it upserts the outdated equipments.
     *
     * @param equipments The list of remote [Equipment] objects to synchronize locally.
     */
    private suspend fun syncEquipmentsInDatabase(equipments: List<Equipment>) {
        val localEquipmentsMap = getEquipmentsByUuidsFromDatabase(uuids = equipments.map { it.uuid }).associateBy { it.uuid }
        equipments.forEach { equipment ->
            val localEquipment = localEquipmentsMap[equipment.uuid]
            if (localEquipment == null || equipment.modifiedAt >= localEquipment.modifiedAt) upsertEquipmentInDatabase(equipment = equipment)
        }
    }

    /**
     * Retrieves equipments matching the given UUIDs from the local database, in chunks.
     * SQLite limits the number of bound parameters allowed in a single statement, so large lists are split into batches before querying.
     *
     * @param uuids The equipment UUIDs to look up.
     * @return The matching [EquipmentSchema] entities, merged across all chunks.
     */
    private suspend fun getEquipmentsByUuidsFromDatabase(uuids: List<Uuid>): List<EquipmentSchema> = buildList {
        uuids.chunked(size = ClientConfigs.value.batchSize).forEach { uuidChunk ->
            addAll(elements = equipmentDao.getEquipmentsByUuids(equipmentUuids = uuidChunk).awaitAsList())
        }
    }

    /**
     * Inserts or updates an equipment in the local database.
     *
     * @param equipment The [Equipment] domain model containing the details to save.
     * @return `true` if the equipment was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertEquipmentInDatabase(equipment: Equipment): Boolean =
        equipmentDao.upsertEquipment(Equipment = equipment.toEquipmentSchema()) > 0

    /**
     * Deletes the local equipments deleted longer than [ServerConfigs.tombstoneRetention] ago and, after a full sync, the equipments it didn't receive.
     * The equipments with a pending or running job are kept.
     *
     * @param receivedUuids The uuids of the equipments a full sync received, or `null` after a delta sync.
     */
    private suspend fun deleteStaleEquipmentsFromDatabase(receivedUuids: Set<Uuid>?) {
        val before = now() - ServerConfigs.value.tombstoneRetention.milliseconds
        val purged = equipmentDao.getDeletedEquipments().awaitAsList().filter { it.deletedAt < before }.map { it.uuid }
        val unreceived = receivedUuids?.let { received -> equipmentDao.getEquipmentUuids().awaitAsList().filterNot { it in received } }.orEmpty()
        val active = scheduler.getActiveEntityUuids(entityType = EntityType.EQUIPMENT)
        ((purged + unreceived).toSet() - active).chunked(size = ClientConfigs.value.batchSize).forEach { equipmentDao.deleteEquipmentsByUuids(equipmentUuids = it) }
    }

    companion object {
        private const val TAG = "EquipmentGateway"
    }
}
