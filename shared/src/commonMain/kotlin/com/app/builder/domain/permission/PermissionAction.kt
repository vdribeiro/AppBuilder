package com.app.builder.domain.permission

import kotlinx.serialization.Serializable

/** The things an account can be granted to do with the rows of a [PermissionType]. */
@Serializable
enum class PermissionAction {
    /** Reading rows. */
    READ,
    /** Creating new rows. */
    CREATE,
    /** Changing stored rows. */
    EDIT,
    /** Deleting rows. */
    DELETE,
    /** Linking a row to rows of another type that are not users, and removing those links. For example, linking a building to an equipment. */
    LINK,
    /** Linking a row to users, and removing those links. For example, linking a building to a user. */
    LINK_USER,
    /** Sending a push to selected users. */
    SEND,
    /** Sending a push to all users. */
    BROADCAST,
    /** Using a feature that stores no rows, such as NFC. */
    USE
}
