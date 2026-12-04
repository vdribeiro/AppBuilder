package com.app.builder.data.database.table

/** Table for storing materials. */
object MaterialTable: SyncedTable(name = "material") {
    /** The name of the material. */
    val name = text(name = "name")
    /** The descriptive content detailing the material. */
    val description = text(name = "description")
}