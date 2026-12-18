package com.app.builder.data.database.table

/** Table for storing roles. */
object RoleTable: SyncedTable(name = "role") {
    /** The name of the role. */
    val name = text(name = "name")
    /** The descriptive content detailing the role. */
    val description = text(name = "description")
    /** The permissions of the role, stored as JSON-encoded text and keyed by permission type. */
    val permissions = text(name = "permissions")
}
