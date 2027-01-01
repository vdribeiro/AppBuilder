package com.app.builder.ui.feature.building

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.building.Building
import com.app.builder.domain.building.Building.Property
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.lifecycle.hostViewModel

/** The building properties by key, labelled by their translation keys. */
internal val buildingProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The building properties shown by default. */
internal val buildingVisibleProperties = listOf(
    Property.NAME,
    Property.DESCRIPTION,
    Property.ADDRESS,
).map { it.name }

/**
 * Gets the building filters store shared by the navigation host, creating it on first use.
 *
 * @return The building filters store.
 */
@Composable
internal fun buildingFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(actionBarFile = AppFile.buildingPreferences)) {
    FiltersStore.get(
        properties = buildingProperties,
        actionBarFile = AppFile.buildingPreferences,
        sortProperty = Property.MODIFIED_AT.name,
        sortAscending = false,
        showMineToggle = true,
        visibleProperties = buildingVisibleProperties
    )
}

/**
 * The default building filters, the same [buildingFiltersStore] starts with.
 */
internal val buildingFilterDefaults: ActionBarFile.Data = ActionBarFile.Data(
    searchableProperties = buildingProperties.keys.toList(),
    sortAscending = false,
    sortProperty = Property.MODIFIED_AT.name,
    visibleProperties = buildingVisibleProperties,
)

/**
 * Keeps the buildings matching [actionBarData]: only those in [mineUuids] while they are the only ones shown, leaves out the deleted ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The building filters.
 * @param mineUuids The UUIDs of the buildings linked to the current user.
 * @return The matching buildings, sorted.
 */
internal fun List<Building>.filtered(actionBarData: ActionBarFile.Data, mineUuids: Set<Uuid> = emptySet()): List<Building> {
    val comparator = buildingComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { !actionBarData.showMine || it.uuid in mineUuids }
        .filter { actionBarData.showDeleted || it.deletedAt == null }
        .filter { it.matchesSearch(search = actionBarData.search, searchableProperties = actionBarData.searchableProperties) }
        .let { if (comparator == null) it else it.sortedWith(comparator = comparator) }
}

/**
 * Checks whether this building's searchable properties contain the given [search] text.
 *
 * @param search Search text to look for; an empty or blank value always matches.
 * @param searchableProperties Names of the [Property] values to search within.
 * @return `true` if any of the searchable properties contains [search], ignoring case.
 */
private fun Building.matchesSearch(search: String, searchableProperties: List<String>): Boolean {
    return search.isBlank() || searchableProperties.any { property ->
        when (property) {
            Property.UUID.name -> uuid.toString()
            Property.NAME.name -> name
            Property.DESCRIPTION.name -> description
            Property.ADDRESS.name -> address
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
 * @param sortProperty Name of the [Building.Property] to sort by.
 * @param sortAscending Whether the comparator should sort in ascending order.
 * @return Comparator for the given property, or `null` if it doesn't match a known [Building.Property].
 */
private fun buildingComparator(sortProperty: String, sortAscending: Boolean): Comparator<Building>? {
    val comparator = when (sortProperty) {
        Property.UUID.name -> compareBy<Building> { it.uuid.toString() }
        Property.CREATED_AT.name -> compareBy { it.createdAt }
        Property.MODIFIED_AT.name -> compareBy { it.modifiedAt }
        Property.DELETED_AT.name -> compareBy { it.deletedAt }
        Property.NAME.name -> compareBy { it.name }
        Property.DESCRIPTION.name -> compareBy { it.description }
        Property.ADDRESS.name -> compareBy { it.address }
        Property.COORDINATES.name -> compareBy({ it.latitude }, { it.longitude })
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/**
 * Gets the building properties named in this list.
 *
 * @return The [Property] values whose names are in this list.
 */
internal fun List<String>.toBuildingProperties(): ImmutableSet<Property> = Property.entries.filter { it.name in this }.toImmutableSet()

/** The translation key of the building field's label. */
private val Property.translationKey: String
    get() = when (this) {
        Property.UUID -> "building_uuid"
        Property.CREATED_AT -> "building_created_at"
        Property.MODIFIED_AT -> "building_modified_at"
        Property.DELETED_AT -> "building_deleted_at"
        Property.NAME -> "building_name"
        Property.DESCRIPTION -> "building_description"
        Property.ADDRESS -> "building_address"
        Property.COORDINATES -> "building_coordinates"
    }
