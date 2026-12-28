package com.app.builder.domain.gateway.buildinguser

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.BuildingSchema
import com.app.builder.data.database.UserSchema
import com.app.builder.data.database.asFlow
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.building.Building
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.gateway.account.filterMine
import com.app.builder.domain.gateway.account.flatMapPermissions
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.gateway.authentication.toUser
import com.app.builder.domain.gateway.building.toBuilding
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.scope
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
import com.app.builder.domain.user.User
import database.AppDatabase

/**
 * Gateway implementation for Building User Use Cases and Repository.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property database The SQLite database instance for building user data.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background building users.
 */
class BuildingUserGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): BuildingUserUseCases, BuildingUserRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Query interface for the building users table. */
    private val buildingUserDao = database.buildingUserQueries

    /** Whether the account can read only the buildings linked to its user, and not every building: [PermissionAction.READ] is granted in [PermissionScope.MINE]. */
    private val readsOwnBuildings get() = account.permissions.scope(permissionType = PermissionType.BUILDING, action = PermissionAction.READ) == PermissionScope.MINE

    /** The unique identifiers of the buildings linked to the user of the account, or `null` when the account reads every building. */
    private val ownBuildingUuids: Flow<List<Uuid>>?
        get() = database.buildingUserQueries.getLinkedBuildingUuids(userUuid = account.userUuid).asFlow { it }.takeIf { readsOwnBuildings }

    override fun observeUsersInBuilding(buildingUuid: Uuid): Flow<List<User>> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = emptyList()) }

        return@flatMapPermissions buildingUserDao.getUsersInBuilding(buildingUuid = buildingUuid, mapper = ::UserSchema)
            .asFlow { it.toUser() }
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_USER) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe the users in building $buildingUuid", throwable = it)
                emit(value = emptyList())
            }
    }

    override fun observeBuildingsOfUser(userUuid: Uuid): Flow<List<Building>> = currentAccount.flatMapPermissions {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@flatMapPermissions flowOf(value = emptyList()) }

        return@flatMapPermissions buildingUserDao.getBuildingsOfUser(userUuid = userUuid, mapper = ::BuildingSchema)
            .asFlow { it.toBuilding() }
            .filterMine(mine = ownBuildingUuids, uuidOf = { it.uuid })
            .onStart { scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_USER) }
            .flowOn(context = Dispatcher.IO)
            .catch {
                Telemetry.error(tag = TAG, message = "Unable to observe the buildings of user $userUuid", throwable = it)
                emit(value = emptyList())
            }
    }

    override suspend fun upsertBuildingUser(buildingUser: BuildingUser) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.LINK_USER)?.let { return@withContext }

        val link = database.safeTransaction {
            val storedCreatedAt = buildingUserDao.getBuildingUsersByUuids(buildingUserUuids = listOf(buildingUser.uuid)).awaitAsList().firstOrNull()?.createdAt
            buildingUser.copy(createdAt = storedCreatedAt ?: buildingUser.createdAt)
                .also { upsertBuildingUserInDatabase(buildingUser = it) }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert building user", throwable = it)
        }.getOrDefault(defaultValue = buildingUser)
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = link.uuid,
            entityType = EntityType.BUILDING_USER,
            type = Job.Type.POST,
            payload = encode(value = link)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncBuildingUsers() = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_USER)
    }

    override suspend fun syncBuildingUser(uuid: Uuid) = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext }

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.BUILDING_USER, entityUuid = uuid)
    }

    override suspend fun executeSyncBuildingUsers(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncCollection<BuildingUser>(
            tag = TAG,
            name = "building users",
            job = job,
            database = database,
            url = URL.BuildingUsers,
            lastSyncKey = if (readsOwnBuildings) SyncFile.Key.OWN_BUILDING_USERS_LAST_SYNC_UTC else SyncFile.Key.BUILDING_USERS_LAST_SYNC_UTC,
            lastSyncUserUuid = account.userUuid.takeIf { readsOwnBuildings },
            uuidOf = { it.uuid },
            receivedAtOf = { it.receivedAt },
            savePage = ::syncBuildingUsersInDatabase,
            deleteStale = { receivedUuids ->
                scheduler.deleteStaleRows(
                    entityType = EntityType.BUILDING_USER,
                    receivedUuids = receivedUuids,
                    getDeleted = { buildingUserDao.getDeletedBuildingUsers().awaitAsList().map { it.uuid to it.deletedAt } },
                    getUuids = { buildingUserDao.getBuildingUserUuids().awaitAsList() },
                    delete = { buildingUserDao.deleteBuildingUsersByUuids(buildingUserUuids = it) }
                )
            }
        )
    }

    override suspend fun executeSyncBuildingUser(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.READ, scope = PermissionScope.MINE)?.let { return@withContext it.toJobResult() }

        httpClient.syncItem<BuildingUser>(
            tag = TAG,
            name = "building user",
            job = job,
            database = database,
            url = URL.BuildingUsers,
            save = { syncBuildingUsersInDatabase(buildingUsers = listOf(it)) }
        )
    }

    override suspend fun executeUpsertBuildingUser(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.BUILDING, action = PermissionAction.LINK_USER)?.let { return@withContext it.toJobResult() }

        httpClient.postItem<BuildingUser>(
            tag = TAG,
            name = "building user",
            job = job,
            database = database,
            url = URL.BuildingUsers,
            save = { syncBuildingUsersInDatabase(buildingUsers = listOf(it)) }
        )
    }

    /**
     * Saves the building users that have no local row, or that are not older than it.
     *
     * @param buildingUsers The building users to save.
     */
    private suspend fun syncBuildingUsersInDatabase(buildingUsers: List<BuildingUser>) = mergePage(
        items = buildingUsers,
        uuidOf = { it.uuid },
        modifiedAtOf = { it.modifiedAt },
        getLocal = { uuids -> buildingUserDao.getBuildingUsersByUuids(buildingUserUuids = uuids).awaitAsList().map { it.uuid to it.modifiedAt } },
        upsert = { upsertBuildingUserInDatabase(buildingUser = it) }
    )

    /**
     * Inserts or updates a building user in the local database.
     *
     * @param buildingUser The [BuildingUser] domain model containing the details to save.
     * @return `true` if the building user was successfully upserted; `false` if no rows were affected.
     */
    private suspend fun upsertBuildingUserInDatabase(buildingUser: BuildingUser): Boolean =
        buildingUserDao.upsertBuildingUser(BuildingUser = buildingUser.toBuildingUserSchema()) > 0

    companion object {
        private const val TAG = "BuildingUserGateway"
    }
}
