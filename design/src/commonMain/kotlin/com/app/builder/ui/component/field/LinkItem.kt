package com.app.builder.ui.component.field

import androidx.compose.runtime.Stable
import com.app.builder.core.security.uuid

/**
 * An entity linked to the one being shown.
 *
 * @property uuid A unique identifier of the linked entity. Defaults to a random UUID.
 * @property name The name of the linked entity, shown as given.
 * @property deleted Whether the linked entity is deleted, which dims its row.
 * @property extra The value the link carries, or `null` when it carries none.
 * @property locked Whether the link cannot be changed, which hides its remove button and keeps its [extra] read-only while editing.
 */
@Stable
data class LinkItem(
    val uuid: String = uuid().toString(),
    val name: String = "",
    val deleted: Boolean = false,
    val extra: LinkExtra? = null,
    val locked: Boolean = false,
)
