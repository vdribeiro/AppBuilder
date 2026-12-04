package com.app.builder.data.database.table

/** Table for storing building materials. */
object BuildingMaterialTable: SyncedTable(name = "building_material") {
    /** The unique identifier of the linked building. */
    val buildingUuid = uuid(name = "building_uuid")
    /** The unique identifier of the linked material. */
    val materialUuid = uuid(name = "material_uuid")
    /** The quantity of the material stored in the building. */
    val quantity = integer(name = "quantity")
}
