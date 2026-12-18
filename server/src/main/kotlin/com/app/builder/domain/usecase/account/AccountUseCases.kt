package com.app.builder.domain.usecase.account

import kotlin.time.Instant
import kotlin.uuid.Uuid
import com.app.builder.core.config.ServerConfigs
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.usecase.Outcome

/** Defines the business workflows for managing accounts. */
interface AccountUseCases {

    /**
     * Gets a page of the accounts stored since the given time, newest first.
     *
     * @param userUuid The user whose account is returned, or `null` to return the accounts of every user.
     * @param lastSyncUtc The time from which stored accounts are returned.
     * @param cursorUtc The `receivedAt` of the last account of the previous page, or `null` for the first page.
     * @param cursorUuid The user UUID of the last account of the previous page, or `null` for the first page.
     * @param pageSize The maximum number of entries to return, clamped to [ServerConfigs.maxPageSize].
     * @return [Outcome.Success] with the [Account] objects, or [Outcome.Error] when the operation failed.
     */
    suspend fun getAccounts(
        userUuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Account>>

    /**
     * Gets the account of a single user.
     *
     * @param userUuid The unique identifier of the user the account belongs to.
     * @return [Outcome.Success] with the [Account], [Outcome.NotFound] when the user has no account, or [Outcome.Error] when the operation failed.
     */
    suspend fun getAccount(userUuid: Uuid): Outcome<Account>

    /**
     * Updates the username, permissions, login methods, minimum tag login tier and deleted state of an existing account, leaving its password unchanged, and stamps it with the current time as its `receivedAt`.
     * When the account is deleted, the device tokens of its user are removed too. When its login methods no longer hold the tag, its tag and PIN are removed too.
     * The update is refused when it would leave no active account granted [PermissionAction.EDIT] on [PermissionType.ACCOUNT].
     *
     * @param account The [account] to update.
     * @return [Outcome.Success] when updated, [Outcome.NotFound] when the user has no account, [Outcome.Conflict] when another account has the username, [Outcome.Invalid] when the account has no login method or no active account would keep account write permission, or [Outcome.Error] when the operation failed.
     */
    suspend fun upsertAccount(account: Account): Outcome<Unit>
}
