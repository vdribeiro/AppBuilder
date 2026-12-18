package com.app.builder.data.database.table

/** Table for storing tasks. */
object TaskTable: SyncedTable(name = "task") {
    /** The title of the task. */
    val title = text(name = "title")
    /** The descriptive content detailing the task. */
    val description = text(name = "description")
    /** The state of the task. */
    val state = text(name = "state")
    /** The unique identifier of the user the task is assigned to. */
    val userUuid = uuid(name = "user_uuid")

    init {
        index(isUnique = false, userUuid, receivedAt, uuid)
    }
}
