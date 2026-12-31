package com.app.builder.domain.gateway.file

import com.app.builder.data.database.FileMetadataSchema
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
