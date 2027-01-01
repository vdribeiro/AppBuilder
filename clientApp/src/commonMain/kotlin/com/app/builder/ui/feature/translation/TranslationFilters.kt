package com.app.builder.ui.feature.translation

import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import androidx.annotation.VisibleForTesting
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.translation.Translation
import com.app.builder.domain.translation.Translation.Property
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.lifecycle.hostViewModel

/** The translation properties by key, labeled by their translation keys. */
@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
internal val translationProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/**
 * Gets the translation filters store shared by the navigation host, creating it on first use.
 *
 * @return The translation filters store.
 */
@Composable
internal fun translationFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(actionBarFile = AppFile.translationPreferences)) {
    FiltersStore.get(
        properties = translationProperties,
        actionBarFile = AppFile.translationPreferences,
        sortProperty = Property.KEY.name,
        sortAscending = true,
        showDeletedToggle = false
    )
}

/**
 * Gets the translation properties named in this list.
 *
 * @return The [Property] values whose names are in this list.
 */
internal fun List<String>.toTranslationProperties(): ImmutableSet<Property> = Property.entries.filter { it.name in this }.toImmutableSet()

/**
 * Keeps the translations matching [actionBarData]: those matching the search, sorted.
 *
 * @param actionBarData The translation filters.
 * @return The matching translations, sorted.
 */
internal fun List<Translation>.filtered(actionBarData: ActionBarFile.Data): List<Translation> {
    val comparator = translationComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { it.matchesSearch(search = actionBarData.search, searchableProperties = actionBarData.searchableProperties) }
        .let { if (comparator == null) it else it.sortedWith(comparator = comparator) }
}

/**
 * Gets the text of the given [property].
 *
 * @param property Name of the [Property] to read.
 * @return The property's text, or `null` if it doesn't match a known [Property].
 */
private fun Translation.text(property: String): String? = when (property) {
    Property.KEY.name -> key
    Property.VALUE.name -> value
    else -> null
}

/**
 * Checks whether this translation's searchable properties contain the given [search] text.
 *
 * @param search Search text to look for; an empty or blank value always matches.
 * @param searchableProperties Names of the [Property] values to search within.
 * @return `true` if any of the searchable properties contains [search], ignoring case.
 */
private fun Translation.matchesSearch(search: String, searchableProperties: List<String>): Boolean =
    search.isBlank() || searchableProperties.any { text(property = it)?.contains(other = search, ignoreCase = true) == true }

/**
 * Builds a comparator for the given [sortProperty], reversed when [sortAscending] is `false`.
 *
 * @param sortProperty Name of the [Property] to sort by.
 * @param sortAscending Whether the comparator should sort in ascending order.
 * @return Comparator for the given property, or `null` if it doesn't match a known [Property].
 */
private fun translationComparator(sortProperty: String, sortAscending: Boolean): Comparator<Translation>? {
    val comparator = when (sortProperty) {
        Property.KEY.name -> compareBy<Translation> { it.key }
        Property.VALUE.name -> compareBy { it.value }
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/** The translation key of the translation field's label. */
private val Property.translationKey: String
    get() = when (this) {
        Property.KEY -> "translation_key"
        Property.VALUE -> "translation_value"
    }
