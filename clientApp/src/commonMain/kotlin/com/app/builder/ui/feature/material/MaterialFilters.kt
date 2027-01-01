package com.app.builder.ui.feature.material

import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.material.Material
import com.app.builder.domain.material.Material.Property
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.lifecycle.hostViewModel

/** The material properties by key, labelled by their translation keys. */
internal val materialProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The material properties shown by default. */
internal val materialVisibleProperties = listOf(
    Property.NAME,
    Property.DESCRIPTION,
).map { it.name }

/**
 * Gets the material filters store shared by the navigation host, creating it on first use.
 *
 * @return The material filters store.
 */
@Composable
internal fun materialFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(actionBarFile = AppFile.materialPreferences)) {
    FiltersStore.get(
        properties = materialProperties,
        actionBarFile = AppFile.materialPreferences,
        sortProperty = Property.MODIFIED_AT.name,
        sortAscending = false,
        visibleProperties = materialVisibleProperties
    )
}

/**
 * The default material filters, the same [materialFiltersStore] starts with.
 */
internal val materialFilterDefaults: ActionBarFile.Data = ActionBarFile.Data(
    searchableProperties = materialProperties.keys.toList(),
    sortAscending = false,
    sortProperty = Property.MODIFIED_AT.name,
    visibleProperties = materialVisibleProperties,
)

/**
 * Keeps the materials matching [actionBarData]: leaves out the deleted ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The material filters.
 * @return The matching materials, sorted.
 */
internal fun List<Material>.filtered(actionBarData: ActionBarFile.Data): List<Material> {
    val comparator = materialComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { actionBarData.showDeleted || it.deletedAt == null }
        .filter { it.matchesSearch(search = actionBarData.search, searchableProperties = actionBarData.searchableProperties) }
        .let { if (comparator == null) it else it.sortedWith(comparator = comparator) }
}

/**
 * Checks whether this material's searchable properties contain the given [search] text.
 *
 * @param search Search text to look for; an empty or blank value always matches.
 * @param searchableProperties Names of the [Property] values to search within.
 * @return `true` if any of the searchable properties contains [search], ignoring case.
 */
private fun Material.matchesSearch(search: String, searchableProperties: List<String>): Boolean {
    return search.isBlank() || searchableProperties.any { property ->
        when (property) {
            Property.UUID.name -> uuid.toString()
            Property.NAME.name -> name
            Property.DESCRIPTION.name -> description
            Property.CREATED_AT.name -> createdAt.toString()
            Property.MODIFIED_AT.name -> modifiedAt.toString()
            Property.DELETED_AT.name -> deletedAt?.toString()
            else -> null
        }?.contains(other = search, ignoreCase = true) == true
    }
}

/**
 * Builds a comparator for the given [sortProperty], reversed when [sortAscending] is `false`.
 *
 * @param sortProperty Name of the [Material.Property] to sort by.
 * @param sortAscending Whether the comparator should sort in ascending order.
 * @return Comparator for the given property, or `null` if it doesn't match a known [Material.Property].
 */
private fun materialComparator(sortProperty: String, sortAscending: Boolean): Comparator<Material>? {
    val comparator = when (sortProperty) {
        Property.UUID.name -> compareBy<Material> { it.uuid.toString() }
        Property.CREATED_AT.name -> compareBy { it.createdAt }
        Property.MODIFIED_AT.name -> compareBy { it.modifiedAt }
        Property.DELETED_AT.name -> compareBy { it.deletedAt }
        Property.NAME.name -> compareBy { it.name }
        Property.DESCRIPTION.name -> compareBy { it.description }
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/**
 * Gets the material properties named in this list.
 *
 * @return The [Property] values whose names are in this list.
 */
internal fun List<String>.toMaterialProperties(): ImmutableSet<Property> = Property.entries.filter { it.name in this }.toImmutableSet()

/** The translation key of the material field's label. */
private val Property.translationKey: String
    get() = when (this) {
        Property.UUID -> "material_uuid"
        Property.CREATED_AT -> "material_created_at"
        Property.MODIFIED_AT -> "material_modified_at"
        Property.DELETED_AT -> "material_deleted_at"
        Property.NAME -> "material_name"
        Property.DESCRIPTION -> "material_description"
    }
