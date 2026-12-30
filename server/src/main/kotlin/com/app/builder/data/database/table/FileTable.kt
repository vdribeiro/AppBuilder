package com.app.builder.data.database.table

/** Table for storing file metadata. */
object FileTable: SyncedTable(name = "file") {
    /** The name of the file. */
    val name = text(name = "name")
    /** The media type of the content. */
    val contentType = text(name = "content_type")
    /** The SHA-256 of the content, as lowercase hex. */
    val checksum = text(name = "checksum")
    /** The size of the content, in bytes, or `null` while the content matching [checksum] is not uploaded. */
    val size = long(name = "size").nullable()
    /** Whether every user that reads files can read the file. */
    val public = bool(name = "public")
    /** The unique identifier of the user that owns the file. */
    val userUuid = uuid(name = "user_uuid")

    init {
        index(isUnique = false, userUuid, receivedAt, uuid)
    }
}
