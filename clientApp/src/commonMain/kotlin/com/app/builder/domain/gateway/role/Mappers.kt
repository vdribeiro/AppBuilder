package com.app.builder.domain.gateway.role

import com.app.builder.data.database.RoleSchema
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.permission.Permissions
import com.app.builder.domain.role.Role

/**
 * Maps a [RoleSchema] entity to a [Role] domain model.
 *
 * @return The corresponding [Role] instance.
 */
fun RoleSchema.toRole(): Role = Role(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    name = name,
    description = description,
    permissions = decode<Permissions>(value = permissions).orEmpty()
)

/**
 * Maps a [Role] domain model to a [RoleSchema] entity.
 *
 * @return The corresponding [RoleSchema] instance.
 */
fun Role.toRoleSchema(): RoleSchema = RoleSchema(
    uuid = uuid,
    modifiedAt = modifiedAt,
    createdAt = createdAt,
    deletedAt = deletedAt,
    name = name,
    description = description,
    permissions = encode(value = permissions).orEmpty()
)
