package com.app.builder.domain.usecase.account

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.SortOrder
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.select
import org.jetbrains.exposed.v1.r2dbc.update
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.kotlin.toEnumOrNull
import com.app.builder.core.locale.now
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.DeviceTokenTable
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.account.Account
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.account.TagLoginTier
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.Permissions
import com.app.builder.domain.permission.grants
import com.app.builder.domain.usecase.Outcome

/**
 * Gateway implementation for accounts use cases. Password, tag and PIN hashes are never read, and the tag and PIN are never written.
 *
 * @property database The database instance used to execute transactions.
 */
class AccountGateway(
    private val database: R2dbcDatabase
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
            if (account.loginMethods.isEmpty()) {
                Telemetry.error(tag = TAG, message = "Rejected the account of user ${account.userUuid}, it has no login method")
                return@safeTransaction Outcome.Invalid
            }
            if (!keepsAccountEditor(account = account)) {
                Telemetry.error(tag = TAG, message = "Rejected the account of user ${account.userUuid}, no active account would keep account write permission")
                return@safeTransaction Outcome.Invalid
            }

            UserAccountTable.update(where = { UserAccountTable.userUuid eq account.userUuid }) {
                it[UserAccountTable.modifiedAt] = account.modifiedAt
                it[UserAccountTable.receivedAt] = now()
                it[UserAccountTable.deletedAt] = account.deletedAt
                it[UserAccountTable.username] = account.username
                it[UserAccountTable.permissions] = encode(value = account.permissions).orEmpty()
                it[UserAccountTable.loginMethods] = encode(value = account.loginMethods).orEmpty()
                it[UserAccountTable.minTagLoginTier] = account.minTagLoginTier.name
                if (LoginMethod.TAG !in account.loginMethods) {
                    it[UserAccountTable.tagHash] = null
                    it[UserAccountTable.tagCreatedAt] = null
                    it[UserAccountTable.pinHash] = null
                    it[UserAccountTable.pinSetAt] = null
                    it[UserAccountTable.pinAttempts] = 0
                }
            }
            if (account.deletedAt != null) DeviceTokenTable.deleteWhere { DeviceTokenTable.userUuid eq account.userUuid }
            Outcome.Success(data = Unit)
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to upsert the account of user ${account.userUuid}", throwable = it)
        }.getOrDefault(defaultValue = Outcome.Error)

        return@withContext result
    }

    /**
     * Locks the active accounts and checks that, with [account] stored, at least one active account is still granted [PermissionAction.EDIT] on [PermissionType.ACCOUNT].
     * Must run inside the transaction that stores [account].
     *
     * @param account The account about to be stored.
     * @return `true` if at least one active account can still edit accounts, `false` otherwise.
     */
    private suspend fun keepsAccountEditor(account: Account): Boolean {
        val editors = UserAccountTable
            .select(UserAccountTable.userUuid, UserAccountTable.permissions)
            .where { UserAccountTable.deletedAt.isNull() }
            .orderBy(column = UserAccountTable.userUuid, order = SortOrder.ASC)
            .forUpdate()
            .toList()
            .filter { decode<Permissions>(value = it[UserAccountTable.permissions]).orEmpty().grants(permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT) }
            .map { it[UserAccountTable.userUuid] }
        return when {
            account.userUuid !in editors -> true
            account.deletedAt == null && account.permissions.grants(permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT) -> true
            else -> editors.size > 1
        }
    }

    /**
     * Maps a database row to an [Account] domain model. An unknown minimum tier maps to [TagLoginTier.PIN].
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
        permissions = decode<Permissions>(value = this[UserAccountTable.permissions]).orEmpty(),
        loginMethods = decode<Set<LoginMethod>>(value = this[UserAccountTable.loginMethods]).orEmpty(),
        minTagLoginTier = this[UserAccountTable.minTagLoginTier].toEnumOrNull<TagLoginTier>() ?: TagLoginTier.PIN,
        tagCreatedAt = this[UserAccountTable.tagCreatedAt],
        pinSetAt = this[UserAccountTable.pinSetAt]
    )

    companion object {
        private const val TAG = "AccountGateway"

        /** The [UserAccountTable] columns read into an [Account], leaving out the password, tag and PIN hashes. */
        private val accountColumns = listOf(
            UserAccountTable.userUuid,
            UserAccountTable.modifiedAt,
            UserAccountTable.receivedAt,
            UserAccountTable.deletedAt,
            UserAccountTable.username,
            UserAccountTable.permissions,
            UserAccountTable.loginMethods,
            UserAccountTable.minTagLoginTier,
            UserAccountTable.tagCreatedAt,
            UserAccountTable.pinSetAt
        )
    }
}
