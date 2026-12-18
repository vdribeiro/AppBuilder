package com.app.builder.data.database.table

import org.jetbrains.exposed.v1.datetime.timestamp

/** Table for storing time punches. */
object TimePunchTable: SyncedTable(name = "time_punch") {
    /** The unique identifier of the user that punched the clock. */
    val userUuid = uuid(name = "user_uuid")
    /** The timestamp at which the user punched the clock. */
    val time = timestamp(name = "time")
    /** The source of the time punch. */
    val punchSource = text(name = "source")
    /** The unique identifier of the device location recorded with the time punch. */
    val deviceLocationUuid = uuid(name = "device_location_uuid").nullable()
    /** Why the code the user punched the clock with failed the check of the registered codes, if it did. */
    val warning = text(name = "warning").nullable()

    init {
        index(isUnique = false, userUuid, receivedAt, uuid)
    }
}
