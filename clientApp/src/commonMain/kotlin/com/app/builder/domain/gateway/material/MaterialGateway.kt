package com.app.builder.domain.gateway.material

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
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.MaterialSchema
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
import com.app.builder.domain.material.Material
import com.app.builder.domain.permission.PermissionAction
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
import database.AppDatabase

/**
 * Gateway implementation for Material Use Cases and Repository.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for material data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background materials.
 */
class MaterialGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): MaterialUseCases, MaterialRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the materials table. */
    private val materialDao = database.materialQueries

    override fun observeMaterials(): Flow<List<Material>> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.MATERIAL, action = PermissionAction.READ)?.let { return@flatMapPermissions flowOf(value = emptyList()) }

        return@flatMapPermissions materialDao.getMaterials(mapper = ::MaterialSchema)
            .asFlow { it.toMaterial() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.MATERIAL) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe materials", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeMaterial(uuid: Uuid): Flow<Material?> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.MATERIAL, action = PermissionAction.READ)?.let { return@flatMapPermissions flowOf(value = null) }

        return@flatMapPermissions materialDao.getMaterial(materialUuid = uuid)
            .asFlow { it.toMaterial() }
            .map { it.firstOrNull() }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe material", throwable = it)
                emit(value = null)
            }
    }

    override suspend fun upsertMaterial(material: Material) = withContext(context = Dispatcher.IO) {
        val stored = materialDao.getMaterialsByUuids(materialUuids = listOf(material.uuid)).awaitAsList().firstOrNull()
        account.validateWrite(tag = TAG, permissionType = PermissionType.MATERIAL, stored = stored != null, deleted = material.deletedAt != null, storedDeleted = stored?.deletedAt != null)?.let { return@withContext }

        database.safeTransaction {
            upsertMaterialInDatabase(material = material)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert material", throwable = it)
        }
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = material.uuid,
            entityType = EntityType.MATERIAL,
            type = Job.Type.POST,
            payload = encode(value = material)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncMaterials() = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.MATERIAL, action = PermissionAction.READ)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.MATERIAL)
    }

    override suspend fun syncMaterial(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.MATERIAL, action = PermissionAction.READ)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.MATERIAL, entityUuid = uuid)
    }

    override suspend fun executeSyncMaterials(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.MATERIAL, action = PermissionAction.READ)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<Material>(
            tag = TAG,
            name = "materials",
            job = job,
            database = database,
            url = URL.Materials,
            lastSyncKey = SyncFile.Key.MATERIALS_LAST_SYNC_UTC,
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncMaterialsInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.MATERIAL,
                    receivedUuids = receivedUuids,
                    getDeleted = { materialDao.getDeletedMaterials().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = { materialDao.getMaterialUuids().awaitAsList() },
                    delete = { materialDao.deleteMaterialsByUuids(materialUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncMaterial(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.MATERIAL, action = PermissionAction.READ)?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<Material>(
            tag = TAG,
            name = "material",
            job = job,
            database = database,
            url = URL.Materials,
            save = { syncMaterialsInDatabase(materials = listOf(it)) }
        )
    }

    override suspend fun executeUpsertMaterial(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validateAnyPermission(tag = TAG, permissionType = PermissionType.MATERIAL)?.let { return@withContext it.toJobResult() }

        httpClient.postItem<Material>(
            tag = TAG,
            name = "material",
            job = job,
            database = database,
            url = URL.Materials,
            save = { syncMaterialsInDatabase(materials = listOf(it)) }
        )
    }

    /**
     * Saves the materials that have no local row, or that are not older than it.
     *
     * @param materials The materials to save.
     */
    private suspend fun syncMaterialsInDatabase(materials: List<Material>) = mergePage(
        items = materials,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> materialDao.getMaterialsByUuids(materialUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertMaterialInDatabase(material = it) }
    )

    /**
     * Inserts or updates a material in the local database.
     *
     * @param material The [Material] domain model containing the details to save.
     * @return `true` if the material was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertMaterialInDatabase(material: Material): Boolean =
        materialDao.upsertMaterial(Material = material.toMaterialSchema()) > 0

    companion object {
        private const val TAG = "MaterialGateway"
    }
}
