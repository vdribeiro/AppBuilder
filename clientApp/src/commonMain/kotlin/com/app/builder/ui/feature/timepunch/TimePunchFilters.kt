package com.app.builder.ui.feature.timepunch

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.timepunch.TimePunch.Property
import com.app.builder.domain.user.User
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.lifecycle.hostViewModel

/** The time punch properties by key, labeled by their translation keys. */
internal val timePunchProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The time punch properties shown by default. */
internal val timePunchVisibleProperties = listOf(
    Property.USER_NAME,
    Property.TIME,
    Property.SOURCE,
    Property.WARNING,
).map { it.name }

/**
 * Gets the time punch filters store shared by the navigation host, creating it on first use.
 *
 * @return The time punch filters store.
 */
@Composable
internal fun timePunchFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(actionBarFile = AppFile.timePunchPreferences)) {
    FiltersStore.get(
        properties = timePunchProperties,
        actionBarFile = AppFile.timePunchPreferences,
        sortProperty = Property.TIME.name,
        sortAscending = false,
        showMineToggle = true,
        visibleProperties = timePunchVisibleProperties
    )
}

/**
 * The default time punch filters, the same [timePunchFiltersStore] starts with.
 */
internal val timePunchFilterDefaults: ActionBarFile.Data = ActionBarFile.Data(
    searchableProperties = timePunchProperties.keys.toList(),
    sortAscending = false,
    sortProperty = Property.TIME.name,
    visibleProperties = timePunchVisibleProperties,
)

/**
 * Converts each time punch into a [TimePunchItem] with the name of its user, looked up in [users] and [currentUser].
 *
 * @param users The known users.
 * @param currentUser The current user, or `null` when there is none.
 * @return The time punch items with the names of their users.
 */
internal fun List<TimePunch>.named(users: List<User>, currentUser: User?): List<TimePunchItem> {
    val names = (users + listOfNotNull(currentUser)).associate { it.uuid to it.name }
    return map { TimePunchItem(timePunch = it, userName = names[it.userUuid]) }
}

/**
 * Keeps the time punches matching [actionBarData]: only those of [userUuid] while they are the only ones shown, leaves out the deleted ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The time punch filters.
 * @param userUuid The UUID of the current user, or `null` when there is none.
 * @return The matching time punches, sorted.
 */
internal fun List<TimePunchItem>.filtered(actionBarData: ActionBarFile.Data, userUuid: Uuid? = null): List<TimePunchItem> {
    val comparator = timePunchComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { !actionBarData.showMine || it.timePunch.userUuid == userUuid }
        .filter { actionBarData.showDeleted || it.timePunch.deletedAt == null }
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
private fun TimePunchItem.matchesSearch(search: String, searchableProperties: List<String>): Boolean {
    return search.isBlank() || searchableProperties.any { property ->
        when (property) {
            Property.UUID.name -> timePunch.uuid.toString()
            Property.USER_UUID.name -> timePunch.userUuid.toString()
            Property.USER_NAME.name -> userName
            Property.TIME.name -> timePunch.time.toString()
            Property.SOURCE.name -> timePunch.source.name
            Property.DEVICE_LOCATION_UUID.name -> timePunch.deviceLocationUuid?.toString()
            Property.WARNING.name -> timePunch.warning?.name
            Property.CREATED_AT.name -> timePunch.createdAt.toString()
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
private fun timePunchComparator(sortProperty: String, sortAscending: Boolean): Comparator<TimePunchItem>? {
    val comparator = when (sortProperty) {
        Property.UUID.name -> compareBy<TimePunchItem> { it.timePunch.uuid.toString() }
        Property.CREATED_AT.name -> compareBy { it.timePunch.createdAt }
        Property.MODIFIED_AT.name -> compareBy { it.timePunch.modifiedAt }
        Property.DELETED_AT.name -> compareBy { it.timePunch.deletedAt }
        Property.USER_UUID.name -> compareBy { it.timePunch.userUuid.toString() }
        Property.USER_NAME.name -> compareBy { it.userName }
        Property.TIME.name -> compareBy { it.timePunch.time }
        Property.SOURCE.name -> compareBy { it.timePunch.source }
        Property.DEVICE_LOCATION_UUID.name -> compareBy { it.timePunch.deviceLocationUuid?.toString() }
        Property.WARNING.name -> compareBy { it.timePunch.warning }
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/**
 * Gets the time punch properties named in this list.
 *
 * @return The [Property] values whose names are in this list.
 */
internal fun List<String>.toTimePunchProperties(): ImmutableSet<Property> = Property.entries.filter { it.name in this }.toImmutableSet()

/** The translation key of the time punch field's label. */
private val Property.translationKey: String
    get() = when (this) {
        Property.UUID -> "time_punch_uuid"
        Property.CREATED_AT -> "time_punch_created_at"
        Property.MODIFIED_AT -> "time_punch_modified_at"
        Property.DELETED_AT -> "time_punch_deleted_at"
        Property.USER_UUID -> "time_punch_user_uuid"
        Property.USER_NAME -> "time_punch_user_name"
        Property.TIME -> "time_punch_time"
        Property.SOURCE -> "time_punch_source"
        Property.DEVICE_LOCATION_UUID -> "time_punch_device_location_uuid"
        Property.WARNING -> "time_punch_warning"
    }
