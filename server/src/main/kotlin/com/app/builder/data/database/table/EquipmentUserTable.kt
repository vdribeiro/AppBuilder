package com.app.builder.data.database.table

/** Table for storing equipment users. */
object EquipmentUserTable: SyncedTable(name = "equipment_user") {
    /** The unique identifier of the linked equipment. */
    val equipmentUuid = uuid(name = "equipment_uuid")
    /** The unique identifier of the linked user. */
    val userUuid = uuid(name = "user_uuid")
}
