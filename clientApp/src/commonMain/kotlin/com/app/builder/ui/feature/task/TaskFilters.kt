package com.app.builder.ui.feature.task

import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.task.Task
import com.app.builder.domain.task.Task.Property
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.lifecycle.hostViewModel

/** The task properties by key, labeled by their translation keys. */
internal val taskProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The task properties shown by default. */
internal val taskVisibleProperties = listOf(
    Property.MODIFIED_AT,
    Property.TITLE,
    Property.DESCRIPTION,
    Property.STATE,
).map { it.name }

/**
 * Gets the task filters store shared by the navigation host, creating it on first use.
 *
 * @return The task filters store.
 */
@Composable
internal fun taskFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(storageFile = AppFile.taskPreferences)) {
    FiltersStore.get(
        properties = taskProperties,
        storageFile = AppFile.taskPreferences,
        sortProperty = Property.MODIFIED_AT.name,
        sortAscending = false,
        visibleProperties = taskVisibleProperties
    )
}

/**
 * The default task filters, the same [taskFiltersStore] starts with.
 */
internal val taskFilterDefaults: ActionBarFile.Data = ActionBarFile.Data(
    searchableProperties = taskProperties.keys.toList(),
    sortAscending = false,
    sortProperty = Property.MODIFIED_AT.name,
    visibleProperties = taskVisibleProperties,
)

/**
 * Keeps the tasks matching [actionBarData]: leaves out the deleted ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The task filters.
 * @return The matching tasks, sorted.
 */
internal fun List<Task>.filtered(actionBarData: ActionBarFile.Data): List<Task> {
    val comparator = taskComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { actionBarData.showDeleted || it.deletedAt == null }
        .filter { it.matchesSearch(search = actionBarData.search, searchableProperties = actionBarData.searchableProperties) }
        .let { if (comparator == null) it else it.sortedWith(comparator = comparator) }
}

/**
 * Checks whether this task's searchable properties contain the given [search] text.
 *
 * @param search Search text to look for; an empty or blank value always matches.
 * @param searchableProperties Names of the [Property] values to search within.
 * @return `true` if any of the searchable properties contains [search], ignoring case.
 */
private fun Task.matchesSearch(search: String, searchableProperties: List<String>): Boolean {
    return search.isBlank() || searchableProperties.any { property ->
        when (property) {
            Property.UUID.name -> uuid.toString()
            Property.TITLE.name -> title
            Property.DESCRIPTION.name -> description
            Property.MODIFIED_AT.name -> modifiedAt.toString()
            Property.DELETED_AT.name -> deletedAt?.toString()
            else -> null
        }?.contains(other = search, ignoreCase = true) == true
    }
}

/**
 * Builds a comparator for the given [sortProperty], reversed when [sortAscending] is `false`.
 *
 * @param sortProperty Name of the [Task.Property] to sort by.
 * @param sortAscending Whether the comparator should sort in ascending order.
 * @return Comparator for the given property, or `null` if it doesn't match a known [Task.Property].
 */
private fun taskComparator(sortProperty: String, sortAscending: Boolean): Comparator<Task>? {
    val comparator = when (sortProperty) {
        Property.UUID.name -> compareBy<Task> { it.uuid.toString() }
        Property.MODIFIED_AT.name -> compareBy { it.modifiedAt }
        Property.DELETED_AT.name -> compareBy { it.deletedAt }
        Property.TITLE.name -> compareBy { it.title }
        Property.DESCRIPTION.name -> compareBy { it.description }
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/**
 * Gets the task properties named in this list.
 *
 * @return The [Property] values whose names are in this list.
 */
internal fun List<String>.toTaskProperties(): ImmutableSet<Property> = Property.entries.filter { it.name in this }.toImmutableSet()
