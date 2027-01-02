package com.app.builder.domain.gateway.file

import kotlin.uuid.Uuid
import com.app.builder.data.database.FileMetadataSchema
import com.app.builder.data.storage.PickedFile
import com.app.builder.domain.file.FileMetadata

/**
 * Maps a [FileMetadataSchema] entity to a [FileMetadata] domain model.
 *
 * @return The corresponding [FileMetadata] instance.
 */
fun FileMetadataSchema.toFileMetadata(): FileMetadata = FileMetadata(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    name = name,
    contentType = contentType,
    checksum = checksum,
    size = size,
    public = public_,
    userUuid = userUuid
)

/**
 * Maps a [FileMetadata] domain model to a [FileMetadataSchema] entity.
 *
 * @return The corresponding [FileMetadataSchema] instance.
 */
fun FileMetadata.toFileMetadataSchema(): FileMetadataSchema = FileMetadataSchema(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    name = name,
    contentType = contentType,
    checksum = checksum,
    size = size,
    public_ = public,
    userUuid = userUuid
)

/**
 * Maps a [PickedFile] to the [FileMetadata] of a new private file.
 *
 * @param uuid The UUID of the file.
 * @param checksum The checksum of the content.
 * @param userUuid The UUID of the user who owns the file.
 * @return The corresponding [FileMetadata] instance.
 */
fun PickedFile.toFileMetadata(uuid: Uuid, checksum: String, userUuid: Uuid): FileMetadata = FileMetadata(
    uuid = uuid,
    name = name,
    contentType = contentType,
    checksum = checksum,
    userUuid = userUuid
)
