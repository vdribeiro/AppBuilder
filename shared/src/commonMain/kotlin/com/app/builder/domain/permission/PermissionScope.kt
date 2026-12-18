package com.app.builder.domain.permission

import kotlinx.serialization.Serializable

/** Which rows a granted [PermissionAction] applies to. [MINE] is the narrower scope and [ALL] the wider one. */
@Serializable
enum class PermissionScope {
    /** Only the account's own rows: the rows that belong to the user of the account, such as its time punches, and the buildings and equipments linked to that user. */
    MINE,
    /** Every row. */
    ALL
}
