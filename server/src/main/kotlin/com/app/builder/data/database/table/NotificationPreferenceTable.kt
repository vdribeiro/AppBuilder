package com.app.builder.data.database.table

import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.datetime.timestamp

/** Table for storing the notification choices of each user, one row per entity type the user changed. */
object NotificationPreferenceTable: Table(name = "notification_preference") {
    /** The unique identifier of the user the choice belongs to. */
    val userUuid = reference(name = "user_uuid", refColumn = UserTable.uuid)
    /** The entity type the choice is about. */
    val entityType = text(name = "entity_type")
    /** Whether notifications of the entity type are shown to the user. */
    val shown = bool(name = "shown")
    /** When the user made the choice. */
    val modifiedAt = timestamp(name = "modified_at")

    override val primaryKey = PrimaryKey(userUuid, entityType)
}
