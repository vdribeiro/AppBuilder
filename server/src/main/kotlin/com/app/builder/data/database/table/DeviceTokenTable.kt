package com.app.builder.data.database.table

import org.jetbrains.exposed.v1.core.Table

/** Table for storing device tokens. */
object DeviceTokenTable: Table(name = "device_token") {
    /** The unique identifier of the device the token belongs to. */
    val deviceUuid = uuid(name = "device_uuid")
    /** The unique identifier of the user who owns the device. */
    val userUuid = reference(name = "user_uuid", refColumn = UserTable.uuid)
    /** The Firebase installation ID of the device. */
    val token = text(name = "token").index()
    /** The operating system of the device. */
    val os = text(name = "os")

    override val primaryKey = PrimaryKey(userUuid, deviceUuid)
}
