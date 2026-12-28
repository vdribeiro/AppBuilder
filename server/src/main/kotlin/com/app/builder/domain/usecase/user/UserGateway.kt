package com.app.builder.domain.usecase.user

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.UserTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.toOutcome
import com.app.builder.domain.user.User

/**
 * Gateway implementation for users use cases.
 *
 * @property database The database instance used to execute transactions.
 */
class UserGateway(
    private val database: R2dbcDatabase,
): UserUseCases {

    override suspend fun getUsers(
        uuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<User>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            UserTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize, where = uuid?.let { UserTable.uuid eq it })
                .map { it.toUser() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get users since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getUser(uuid: Uuid): Outcome<User> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            UserTable
                .getRow(uuid = uuid)
                ?.toUser()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get user $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertUser(user: User): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            UserTable.upsertStamped(uuid = user.uuid, createdAt = user.createdAt, modifiedAt = user.modifiedAt, deletedAt = user.deletedAt) {
                it[UserTable.name] = user.name
                it[UserTable.avatar] = user.avatar
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert user ${user.uuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()
    }

    /**
     * Maps a database row to a [User] domain model.
     *
     * @receiver A row from [UserTable].
     * @return The mapped [User].
     */
    private fun ResultRow.toUser(): User = User(
        uuid = this[UserTable.uuid],
        modifiedAt = this[UserTable.modifiedAt],
        createdAt = this[UserTable.createdAt],
        receivedAt = this[UserTable.receivedAt],
        deletedAt = this[UserTable.deletedAt],
        name = this[UserTable.name],
        avatar = this[UserTable.avatar]
    )

    companion object {
        private const val TAG = "UserGateway"
    }
}
