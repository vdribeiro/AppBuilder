package com.app.builder.data.database.table

/** Table for storing building equipments. */
object BuildingEquipmentTable: SyncedTable(name = "building_equipment") {
    /** The unique identifier of the linked building. */
    val buildingUuid = uuid(name = "building_uuid")
    /** The unique identifier of the linked equipment. */
    val equipmentUuid = uuid(name = "equipment_uuid")
}
