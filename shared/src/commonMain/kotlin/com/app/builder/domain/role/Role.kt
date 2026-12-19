package com.app.builder.domain.role

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.domain.permission.Permissions

/**
 * Role entity: a named set of permissions that can be applied to an account.
 *
 * @property uuid The unique, immutable identifier for this role.
 * @property modifiedAt The timestamp indicating when this role was last updated.
 * @property createdAt The timestamp indicating when this role was created, defaulting to [modifiedAt].
 * @property receivedAt The timestamp at which the server last stored this role, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this role was last deleted.
 * @property name The name of the role.
 * @property description The descriptive content detailing the role.
 * @property permissions The permissions of the role: for each permission type, the granted actions and the scope each one is granted in.
 */
@Serializable
data class Role(
    val uuid: Uuid = uuid(),
    val modifiedAt: Instant = now(),
    val createdAt: Instant = modifiedAt,
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val name: String = "",
    val description: String = "",
    val permissions: Permissions = emptyMap()
)
