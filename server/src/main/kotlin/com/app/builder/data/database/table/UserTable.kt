package com.app.builder.data.database.table

/** Table for storing users. */
object UserTable: SyncedTable(name = "user") {
    /** The display name of the user. */
    val name = text(name = "name")
    /** The URL to the user's profile image, or null if not set. */
    val avatar = text(name = "avatar").nullable()
}
