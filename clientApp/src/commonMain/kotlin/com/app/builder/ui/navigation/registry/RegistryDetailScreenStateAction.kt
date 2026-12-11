package com.app.builder.ui.navigation.registry

import com.app.builder.ui.feature.registry.RegistryItem

/**
 * State of the Registry Detail Screen.
 *
 * @property item Registry being viewed, with its payload indented when it is JSON, or `null` while it's still loading.
 */
data class RegistryDetailScreenState(
    val item: RegistryItem? = null,
)
