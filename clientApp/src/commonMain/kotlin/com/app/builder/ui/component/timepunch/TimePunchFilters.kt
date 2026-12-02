package com.app.builder.ui.component.timepunch

import kotlinx.collections.immutable.toImmutableMap
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.TimePunch
import com.app.builder.domain.TimePunch.Property
import com.app.builder.domain.User
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.component.list.TimePunchItem
import com.app.builder.ui.lifecycle.hostViewModel

/** The time punch properties by key, labeled by their translation keys. */
internal val timePunchProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The time punch properties shown by default. */
internal val timePunchVisibleProperties = listOf(
    Property.USER_NAME,
    Property.TIME,
    Property.SOURCE,
).map { it.name }

/**
 * Gets the time punch filters store shared by the navigation host, creating it on first use.
 *
 * @return The time punch filters store.
 */
@Composable
internal fun timePunchFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(storageFile = AppFile.TimePunchPreferences)) {
    FiltersStore.get(
        properties = timePunchProperties,
        storageFile = AppFile.TimePunchPreferences,
        sortProperty = Property.TIME.name,
        sortAscending = false,
        visibleProperties = timePunchVisibleProperties
    )
}

/**
 * The default time punch filters, the same [timePunchFiltersStore] starts with.
 */
internal val timePunchFilterDefaults: AppFile.ActionBarData = AppFile.ActionBarData(
    searchableProperties = timePunchProperties.keys.toList(),
    sortAscending = false,
    sortProperty = Property.TIME.name,
    visibleProperties = timePunchVisibleProperties,
)

/**
 * A time punch with the name of the user that punched the clock.
 *
 * @property timePunch The time punch.
 * @property userName Name of the user that punched the clock, or `null` when it is unknown.
 */
data class NamedTimePunch(val timePunch: TimePunch, val userName: String?)

/**
 * Pairs each time punch with the name of its user, looked up in [users] and [currentUser].
 *
 * @param users The known users.
 * @param currentUser The current user, or `null` when there is none.
 * @return The time punches with the names of their users.
 */
internal fun List<TimePunch>.named(users: List<User>, currentUser: User?): List<NamedTimePunch> {
    val names = (users + listOfNotNull(currentUser)).associate { it.uuid to it.name }
    return map { NamedTimePunch(timePunch = it, userName = names[it.userUuid]) }
}

/**
 * Keeps the time punches matching [actionBarData]: leaves out the deleted ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The time punch filters.
 * @return The matching time punches, sorted.
 */
internal fun List<NamedTimePunch>.filtered(actionBarData: AppFile.ActionBarData): List<NamedTimePunch> {
    val comparator = timePunchComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { actionBarData.showDeleted || it.timePunch.deletedAt == null }
        .filter { it.matchesSearch(search = actionBarData.search, searchableProperties = actionBarData.searchableProperties) }
        .let { if (comparator == null) it else it.sortedWith(comparator = comparator) }
}

/**
 * Checks whether this time punch's searchable properties contain the given [search] text.
 *
 * @param search Search text to look for; an empty or blank value always matches.
 * @param searchableProperties Names of the [Property] values to search within.
 * @return `true` if any of the searchable properties contains [search], ignoring case.
 */
private fun NamedTimePunch.matchesSearch(search: String, searchableProperties: List<String>): Boolean {
    return search.isBlank() || searchableProperties.any { property ->
        when (property) {
            Property.UUID.name -> timePunch.uuid.toString()
            Property.USER_UUID.name -> timePunch.userUuid.toString()
            Property.USER_NAME.name -> userName
            Property.TIME.name -> timePunch.time.toString()
            Property.SOURCE.name -> timePunch.source.name
            Property.DEVICE_LOCATION_UUID.name -> timePunch.deviceLocationUuid?.toString()
            Property.MODIFIED_AT.name -> timePunch.modifiedAt.toString()
            Property.DELETED_AT.name -> timePunch.deletedAt?.toString()
            else -> null
        }?.contains(other = search, ignoreCase = true) == true
    }
}

/**
 * Builds a comparator for the given [sortProperty], reversed when [sortAscending] is `false`.
 *
 * @param sortProperty Name of the [TimePunch.Property] to sort by.
 * @param sortAscending Whether the comparator should sort in ascending order.
 * @return Comparator for the given property, or `null` if it doesn't match a known [TimePunch.Property].
 */
private fun timePunchComparator(sortProperty: String, sortAscending: Boolean): Comparator<NamedTimePunch>? {
    val comparator = when (sortProperty) {
        Property.UUID.name -> compareBy<NamedTimePunch> { it.timePunch.uuid.toString() }
        Property.MODIFIED_AT.name -> compareBy { it.timePunch.modifiedAt }
        Property.DELETED_AT.name -> compareBy { it.timePunch.deletedAt }
        Property.USER_UUID.name -> compareBy { it.timePunch.userUuid.toString() }
        Property.USER_NAME.name -> compareBy { it.userName }
        Property.TIME.name -> compareBy { it.timePunch.time }
        Property.SOURCE.name -> compareBy { it.timePunch.source }
        Property.DEVICE_LOCATION_UUID.name -> compareBy { it.timePunch.deviceLocationUuid?.toString() }
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/**
 * Converts this time punch into a [TimePunchItem], including only the properties named in [visibilityProperties].
 *
 * @param visibilityProperties Names of the [Property] values that should be visible on the item.
 * @param selectedUuid UUID of the selected time punch.
 * @return Time punch item with hidden properties set to `null`.
 */
internal fun NamedTimePunch.toTimePunchItem(visibilityProperties: List<String>, selectedUuid: String?): TimePunchItem = TimePunchItem(
    uuid = timePunch.uuid.toString(),
    selected = timePunch.uuid.toString() == selectedUuid,
    deleted = timePunch.deletedAt != null,
    uuidVisible = Property.UUID.name in visibilityProperties,
    modifiedAt = timePunch.modifiedAt.takeIf { Property.MODIFIED_AT.name in visibilityProperties }?.toString(),
    deletedAt = timePunch.deletedAt.takeIf { Property.DELETED_AT.name in visibilityProperties }?.toString(),
    time = timePunch.time.takeIf { Property.TIME.name in visibilityProperties }?.toString(),
    userUuid = timePunch.userUuid.takeIf { Property.USER_UUID.name in visibilityProperties }?.toString(),
    userName = userName.takeIf { Property.USER_NAME.name in visibilityProperties },
    deviceLocationUuid = timePunch.deviceLocationUuid.takeIf { Property.DEVICE_LOCATION_UUID.name in visibilityProperties }?.toString(),
    nfc = (timePunch.source == TimePunch.Source.NFC).takeIf { Property.SOURCE.name in visibilityProperties }
)
