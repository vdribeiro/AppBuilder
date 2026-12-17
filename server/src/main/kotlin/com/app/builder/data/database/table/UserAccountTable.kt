package com.app.builder.data.database.table

import kotlin.uuid.Uuid
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.datetime.timestamp
import com.app.builder.domain.account.LoginMethod
import com.app.builder.domain.account.TagLoginTier

/** Table for storing user accounts, holding the login credentials and permissions of a user. */
object UserAccountTable: PagedTable(name = "user_account") {
    /** The unique identifier of the user the account belongs to, which also identifies the account. */
    val userUuid = reference(name = "user_uuid", refColumn = UserTable.uuid)
    /** The timestamp indicating when this account was last updated. */
    val modifiedAt = timestamp(name = "modified_at")
    /** The timestamp indicating when this account was disabled, or null while it is active. */
    val deletedAt = timestamp(name = "deleted_at").nullable()
    /** The account's unique login username. */
    val username = text(name = "username").uniqueIndex()
    /** The hashed password used to authenticate the account. */
    val passwordHash = text(name = "password_hash")
    /** The timestamp after which the temporary password set by a password reset stops working, or null while the password was chosen by the user. */
    val temporaryPasswordExpiresAt = timestamp(name = "temporary_password_expires_at").nullable()
    /** The permissions granted to this account, stored as JSON-encoded text and keyed by entity type. */
    val permissions = text(name = "permissions")
    /** The ways the account can log in, stored as a JSON-encoded list of [LoginMethod] names. */
    val loginMethods = text(name = "login_methods").default(defaultValue = "[\"PASSWORD\",\"TAG\"]")
    /** The name of the [TagLoginTier] telling whether the account's tag is enough to log in or also needs its PIN. */
    val minTagLoginTier = text(name = "min_tag_login_tier").default(defaultValue = TagLoginTier.TAG.name)
    /** The hashed secret of the tag of the account, or null while it has none. */
    val tagHash = text(name = "tag_hash").nullable()
    /** The timestamp at which the tag of the account was created, or null while it has none. */
    val tagCreatedAt = timestamp(name = "tag_created_at").nullable()
    /** The hashed PIN of the account, or null while it has none. */
    val pinHash = text(name = "pin_hash").nullable()
    /** The timestamp at which the PIN of the account was set, or null while it has none. */
    val pinSetAt = timestamp(name = "pin_set_at").nullable()
    /** The number of wrong PINs given since the last successful login with the tag or the password. */
    val pinAttempts = integer(name = "pin_attempts").default(defaultValue = 0)

    override val key: Column<Uuid> get() = userUuid

    override val primaryKey = PrimaryKey(firstColumn = userUuid)

    init {
        index(isUnique = false, receivedAt, userUuid)
    }
}
