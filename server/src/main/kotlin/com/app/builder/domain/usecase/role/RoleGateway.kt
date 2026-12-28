package com.app.builder.domain.usecase.role

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.RoleTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.permission.Permissions
import com.app.builder.domain.role.Role
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for roles use cases.
 *
 * @property database The database instance used to execute transactions.
 */
class RoleGateway(
    private val database: R2dbcDatabase
): RoleUseCases {

    override suspend fun getRoles(
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Role>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            RoleTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize)
                .map { it.toRole() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get roles since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getRole(uuid: Uuid): Outcome<Role> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            RoleTable
                .getRow(uuid = uuid)
                ?.toRole()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get role $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertRole(role: Role): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            RoleTable.upsertStamped(uuid = role.uuid, createdAt = role.createdAt, modifiedAt = role.modifiedAt, deletedAt = role.deletedAt) {
                it[RoleTable.name] = role.name
                it[RoleTable.description] = role.description
                it[RoleTable.permissions] = encode(value = role.permissions).orEmpty()
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert role ${role.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()

        return@withContext result
    }

    /**
     * Maps a database row to a [Role] domain model.
     *
     * @receiver A row from the [RoleTable].
     * @return The mapped [Role].
     */
    private fun ResultRow.toRole(): Role = Role(
        uuid = this[RoleTable.uuid],
        modifiedAt = this[RoleTable.modifiedAt],
        createdAt = this[RoleTable.createdAt],
        receivedAt = this[RoleTable.receivedAt],
        deletedAt = this[RoleTable.deletedAt],
        name = this[RoleTable.name],
        description = this[RoleTable.description],
        permissions = decode<Permissions>(value = this[RoleTable.permissions]).orEmpty()
    )

    companion object {
        private const val TAG = "RoleGateway"
    }
}
