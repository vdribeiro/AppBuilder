package com.app.builder.ui.feature.equipment

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipment.Equipment.Property
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.lifecycle.hostViewModel

/** The equipment properties by key, labelled by their translation keys. */
internal val equipmentProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The equipment properties shown by default. */
internal val equipmentVisibleProperties = listOf(
    Property.NAME,
    Property.DESCRIPTION,
    Property.STATUS,
).map { it.name }

/**
 * Gets the equipment filters store shared by the navigation host, creating it on first use.
 *
 * @return The equipment filters store.
 */
@Composable
internal fun equipmentFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(actionBarFile = AppFile.equipmentPreferences)) {
    FiltersStore.get(
        properties = equipmentProperties,
        actionBarFile = AppFile.equipmentPreferences,
        sortProperty = Property.MODIFIED_AT.name,
        sortAscending = false,
        showMineToggle = true,
        visibleProperties = equipmentVisibleProperties
    )
}

/**
 * The default equipment filters, the same [equipmentFiltersStore] starts with.
 */
internal val equipmentFilterDefaults: ActionBarFile.Data = ActionBarFile.Data(
    searchableProperties = equipmentProperties.keys.toList(),
    sortAscending = false,
    sortProperty = Property.MODIFIED_AT.name,
    visibleProperties = equipmentVisibleProperties,
)

/**
 * Keeps the equipments matching [actionBarData]: only those in [mineUuids] while they are the only ones shown, leaves out the deleted ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The equipment filters.
 * @param mineUuids The UUIDs of the equipments linked to the current user.
 * @return The matching equipments, sorted.
 */
internal fun List<Equipment>.filtered(actionBarData: ActionBarFile.Data, mineUuids: Set<Uuid> = emptySet()): List<Equipment> {
    val comparator = equipmentComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { !actionBarData.showMine || it.uuid in mineUuids }
        .filter { actionBarData.showDeleted || it.deletedAt == null }
        .filter { it.matchesSearch(search = actionBarData.search, searchableProperties = actionBarData.searchableProperties) }
        .let { if (comparator == null) it else it.sortedWith(comparator = comparator) }
}

/**
 * Checks whether this equipment's searchable properties contain the given [search] text.
 *
 * @param search Search text to look for; an empty or blank value always matches.
 * @param searchableProperties Names of the [Property] values to search within.
 * @return `true` if any of the searchable properties contains [search], ignoring case.
 */
private fun Equipment.matchesSearch(search: String, searchableProperties: List<String>): Boolean {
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
 * @param sortProperty Name of the [Equipment.Property] to sort by.
 * @param sortAscending Whether the comparator should sort in ascending order.
 * @return Comparator for the given property, or `null` if it doesn't match a known [Equipment.Property].
 */
private fun equipmentComparator(sortProperty: String, sortAscending: Boolean): Comparator<Equipment>? {
    val comparator = when (sortProperty) {
        Property.UUID.name -> compareBy<Equipment> { it.uuid.toString() }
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
 * Gets the equipment properties named in this list.
 *
 * @return The [Property] values whose names are in this list.
 */
internal fun List<String>.toEquipmentProperties(): ImmutableSet<Property> = Property.entries.filter { it.name in this }.toImmutableSet()

/** The translation key of the equipment field's label. */
private val Property.translationKey: String
    get() = when (this) {
        Property.UUID -> "equipment_uuid"
        Property.CREATED_AT -> "equipment_created_at"
        Property.MODIFIED_AT -> "equipment_modified_at"
        Property.DELETED_AT -> "equipment_deleted_at"
        Property.NAME -> "equipment_name"
        Property.DESCRIPTION -> "equipment_description"
        Property.STATUS -> "equipment_status"
    }
