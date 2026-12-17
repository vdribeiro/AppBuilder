package com.app.builder.data.database.table

import com.app.builder.domain.RegisteredCode

/** Table for storing registered codes. */
object RegisteredCodeTable: SyncedTable(name = "registered_code") {
    /** The kind of code. */
    val type = text(name = "type")
    /** What tells the code apart from every other code of its type. */
    val identifier = varchar(name = "identifier", length = RegisteredCode.MAX_IDENTIFIER_LENGTH)
    /** What the instruction of the code does. */
    val instruction = text(name = "instruction")
    /** The type of entity the instruction acts on. */
    val entityType = text(name = "entity_type")
    /** The unique identifier of the entity the instruction acts on, if any. */
    val entityUuid = uuid(name = "entity_uuid").nullable()
    /** The latitude in degrees of the place the code stays in, if any. */
    val latitude = double(name = "latitude").nullable()
    /** The longitude in degrees of the place the code stays in, if any. */
    val longitude = double(name = "longitude").nullable()

    init {
        index(isUnique = false, type, identifier)
    }
}
