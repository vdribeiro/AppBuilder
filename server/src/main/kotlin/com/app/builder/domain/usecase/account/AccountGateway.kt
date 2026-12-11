package com.app.builder.domain.usecase.account

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.select
import org.jetbrains.exposed.v1.r2dbc.update
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.locale.now
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.DeviceTokenTable
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.Account
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.notification.NotificationsUseCases

/**
 * Gateway implementation for accounts use cases. Password hashes are never read.
 *
 * @property database The database instance used to execute transactions.
 * @property notificationsUseCases Used to save a notification for the owner of an account and the users that can read accounts whenever an account is updated.
 */
class AccountGateway(
    private val database: R2dbcDatabase,
    private val notificationsUseCases: NotificationsUseCases
): AccountUseCases {

    override suspend fun getAccounts(
        userUuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Account>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            UserAccountTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize, where = userUuid?.let { UserAccountTable.userUuid eq it }, columns = accountColumns)
                .map { it.toAccount() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get accounts since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getAccount(userUuid: Uuid): Outcome<Account> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            UserAccountTable
                .select(columns = accountColumns)
                .where { UserAccountTable.userUuid eq userUuid }
                .firstOrNull()
                ?.toAccount()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get the account of user $userUuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertAccount(account: Account): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val result = database.safeTransaction {
            val owners = UserAccountTable.select(UserAccountTable.userUuid)
                .where { (UserAccountTable.userUuid eq account.userUuid) or (UserAccountTable.username eq account.username) }
                .toList()
                .map { it[UserAccountTable.userUuid] }
            if (account.userUuid !in owners) return@safeTransaction Outcome.NotFound
            if (owners.any { it != account.userUuid }) {
                Telemetry.error(tag = TAG, message = "Rejected the account of user ${account.userUuid}, the username is taken")
                return@safeTransaction Outcome.Conflict
            }

            UserAccountTable.update(where = { UserAccountTable.userUuid eq account.userUuid }) {
                it[UserAccountTable.modifiedAt] = account.modifiedAt
                it[UserAccountTable.receivedAt] = now()
                it[UserAccountTable.deletedAt] = account.deletedAt
                it[UserAccountTable.username] = account.username
                it[UserAccountTable.permissions] = encode(value = account.permissions).orEmpty()
            }
            if (account.deletedAt != null) DeviceTokenTable.deleteWhere { DeviceTokenTable.userUuid eq account.userUuid }
            Outcome.Success(data = Unit)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert the account of user ${account.userUuid}", throwable = it)
        }.getOrDefault(defaultValue = Outcome.Error)

        if (result is Outcome.Success) {
            notificationsUseCases.saveNotification(
                title = "notification_account",
                description = "notification_account_updated",
                entityType = EntityType.ACCOUNT,
                entityUuid = account.userUuid,
                ownerUuid = account.userUuid
            )
        }

        return@withContext result
    }

    /**
     * Maps a database row to an [Account] domain model.
     *
     * @receiver A row from [UserAccountTable] holding the [accountColumns].
     * @return The mapped [Account].
     */
    private fun ResultRow.toAccount(): Account = Account(
        userUuid = this[UserAccountTable.userUuid],
        modifiedAt = this[UserAccountTable.modifiedAt],
        receivedAt = this[UserAccountTable.receivedAt],
        deletedAt = this[UserAccountTable.deletedAt],
        username = this[UserAccountTable.username],
        permissions = decode<Map<PermissionType, Permission>>(value = this[UserAccountTable.permissions]).orEmpty()
    )

    companion object {
        private const val TAG = "AccountGateway"

        /** The [UserAccountTable] columns read into an [Account], leaving out the password hash. */
        private val accountColumns = listOf(
            UserAccountTable.userUuid,
            UserAccountTable.modifiedAt,
            UserAccountTable.receivedAt,
            UserAccountTable.deletedAt,
            UserAccountTable.username,
            UserAccountTable.permissions
        )
    }
}
