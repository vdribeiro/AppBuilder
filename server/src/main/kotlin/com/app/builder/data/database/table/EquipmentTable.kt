package com.app.builder.data.database.table

/** Table for storing equipments. */
object EquipmentTable: SyncedTable(name = "equipment") {
    /** The name of the equipment. */
    val name = text(name = "name")
    /** The descriptive content detailing the equipment. */
    val description = text(name = "description")
    /** The operating status of the equipment. */
    val status = text(name = "status")
}
