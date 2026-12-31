package com.app.builder.ui.feature.registry

import androidx.compose.runtime.Immutable

/**
 * An item of a registry report.
 *
 * @property key A unique identifier of the item.
 * @property kind The kind of the item, which gives its icon.
 * @property title The translation key of the title.
 * @property subject The translation key of what the title is about, shown after it, or `null` when it has none.
 * @property time The time of the item, as a UTC ISO-8601 string shown as a localized date-time, or `null` when it has none.
 * @property text A text shown as given, or `null` when it has none.
 * @property note The translation key of a note about the item, or `null` when it has none.
 * @property warning The translation key of the warning of the item, or `null` when it has none.
 * @property registryUuid The unique identifier of the registry the item is about, or `null` when it is about none.
 */
@Immutable
data class RegistryReportItem(
    val key: String,
    val kind: RegistryReportKind = RegistryReportKind.OTHER,
    val title: String,
    val subject: String? = null,
    val time: String? = null,
    val text: String? = null,
    val note: String? = null,
    val warning: String? = null,
    val registryUuid: String? = null,
)
