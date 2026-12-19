package com.app.builder.ui.feature.registry

import kotlin.time.Instant
import androidx.compose.runtime.Immutable
import com.app.builder.domain.registry.Registry

/**
 * A registry as shown by [RegistryList] and [RegistryCard].
 *
 * @property registry The registry.
 * @property userName The name of the user that made the request, or `null` when unknown.
 * @property itemName The name of the entity targeted by the request, or `null` when unknown.
 * @property itemTime The time of the entity targeted by the request, shown in place of a missing [itemName], or `null` when it has none.
 * @property actionKey The translation key of the action shown for the registry.
 * @property kind The kind of the action, which gives its icon.
 * @property payload The request body as shown, or `null` when the registry has none.
 * @property device The device that made the request as its brand, model, operating system and operating system version, or `null` when none is known.
 */
@Immutable
data class RegistryItem(
    val registry: Registry,
    val userName: String? = null,
    val itemName: String? = null,
    val itemTime: Instant? = null,
    val actionKey: String = "registry_request_type_${registry.requestType.lowercase()}",
    val kind: RegistryReportKind = RegistryReportKind.OTHER,
    val payload: String? = registry.payload,
    val device: String? = null,
)
