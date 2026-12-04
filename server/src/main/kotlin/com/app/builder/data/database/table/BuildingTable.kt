package com.app.builder.data.database.table

/** Table for storing buildings. */
object BuildingTable: SyncedTable(name = "building") {
    /** The name of the building. */
    val name = text(name = "name")
    /** The descriptive content detailing the building. */
    val description = text(name = "description")
    /** The postal address of the building. */
    val address = text(name = "address")
    /** The latitude of the building in degrees, or `null` when unknown. */
    val latitude = double(name = "latitude").nullable()
    /** The longitude of the building in degrees, or `null` when unknown. */
    val longitude = double(name = "longitude").nullable()
}
