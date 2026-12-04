package com.app.builder.data.database.table

/** Table for storing building users. */
object BuildingUserTable: SyncedTable(name = "building_user") {
    /** The unique identifier of the linked building. */
    val buildingUuid = uuid(name = "building_uuid")
    /** The unique identifier of the linked user. */
    val userUuid = uuid(name = "user_uuid")
}
