package com.app.builder.ui.feature.devicelocation

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.devicelocation.DeviceLocation.Property
import com.app.builder.domain.user.User
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.lifecycle.hostViewModel

/** The device location properties by key, labeled by their translation keys. */
internal val deviceLocationProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The device location properties shown by default. */
internal val deviceLocationVisibleProperties = listOf(
    Property.USER_NAME,
    Property.DEVICE_TIME,
    Property.FIX_TIME,
    Property.COORDINATES,
    Property.ACCURACY,
    Property.ALTITUDE,
).map { it.name }

/**
 * Gets the device location filters store shared by the navigation host, creating it on first use.
 *
 * @return The device location filters store.
 */
@Composable
internal fun deviceLocationFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(actionBarFile = AppFile.deviceLocationPreferences)) {
    FiltersStore.get(
        properties = deviceLocationProperties,
        actionBarFile = AppFile.deviceLocationPreferences,
        sortProperty = Property.DEVICE_TIME.name,
        sortAscending = false,
        showMineToggle = true,
        visibleProperties = deviceLocationVisibleProperties
    )
}

/**
 * The default device location filters, the same [deviceLocationFiltersStore] starts with.
 */
internal val deviceLocationFilterDefaults: ActionBarFile.Data = ActionBarFile.Data(
    searchableProperties = deviceLocationProperties.keys.toList(),
    sortAscending = false,
    sortProperty = Property.DEVICE_TIME.name,
    visibleProperties = deviceLocationVisibleProperties,
)

/**
 * A device location with the name of the user of the device.
 *
 * @property deviceLocation The device location.
 * @property userName Name of the user of the device, or `null` when it is unknown.
 */
data class NamedDeviceLocation(val deviceLocation: DeviceLocation, val userName: String?)

/**
 * Pairs each device location with the name of its user, looked up in [users] and [currentUser].
 *
 * @param users The known users.
 * @param currentUser The current user, or `null` when there is none.
 * @return The device locations with the names of their users.
 */
internal fun List<DeviceLocation>.named(users: List<User>, currentUser: User?): List<NamedDeviceLocation> {
    val names = (users + listOfNotNull(currentUser)).associate { it.uuid to it.name }
    return map { NamedDeviceLocation(deviceLocation = it, userName = names[it.userUuid]) }
}

/**
 * Keeps the device locations matching [actionBarData]: only those of [userUuid] while they are the only ones shown, leaves out the deleted ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The device location filters.
 * @param userUuid The UUID of the current user, or `null` when there is none.
 * @return The matching device locations, sorted.
 */
internal fun List<NamedDeviceLocation>.filtered(actionBarData: ActionBarFile.Data, userUuid: Uuid? = null): List<NamedDeviceLocation> {
    val comparator = deviceLocationComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { !actionBarData.showMine || it.deviceLocation.userUuid == userUuid }
        .filter { actionBarData.showDeleted || it.deviceLocation.deletedAt == null }
        .filter { it.matchesSearch(search = actionBarData.search, searchableProperties = actionBarData.searchableProperties) }
        .let { if (comparator == null) it else it.sortedWith(comparator = comparator) }
}

/**
 * Checks whether this device location's searchable properties contain the given [search] text.
 *
 * @param search Search text to look for; an empty or blank value always matches.
 * @param searchableProperties Names of the [Property] values to search within.
 * @return `true` if any of the searchable properties contains [search], ignoring case.
 */
private fun NamedDeviceLocation.matchesSearch(search: String, searchableProperties: List<String>): Boolean {
    return search.isBlank() || searchableProperties.any { property ->
        when (property) {
            Property.UUID.name -> deviceLocation.uuid.toString()
            Property.CREATED_AT.name -> deviceLocation.createdAt.toString()
            Property.MODIFIED_AT.name -> deviceLocation.modifiedAt.toString()
            Property.DELETED_AT.name -> deviceLocation.deletedAt?.toString()
            Property.USER_UUID.name -> deviceLocation.userUuid.toString()
            Property.USER_NAME.name -> userName
            Property.PROVIDER.name -> deviceLocation.provider
            Property.FIX_TIME.name -> deviceLocation.fixTime.toString()
            Property.DEVICE_TIME.name -> deviceLocation.deviceTime.toString()
            Property.COORDINATES.name -> "${deviceLocation.latitude}, ${deviceLocation.longitude}"
            Property.ALTITUDE.name -> deviceLocation.altitude?.toString()
            Property.ACCURACY.name -> deviceLocation.accuracy.toString()
            Property.BEARING.name -> deviceLocation.bearing?.toString()
            Property.SPEED.name -> deviceLocation.speed?.toString()
            else -> null
        }?.contains(other = search, ignoreCase = true) == true
    }
}

/**
 * Builds a comparator for the given [sortProperty], reversed when [sortAscending] is `false`.
 *
 * @param sortProperty Name of the [DeviceLocation.Property] to sort by.
 * @param sortAscending Whether the comparator should sort in ascending order.
 * @return Comparator for the given property, or `null` if it doesn't match a known [DeviceLocation.Property].
 */
private fun deviceLocationComparator(sortProperty: String, sortAscending: Boolean): Comparator<NamedDeviceLocation>? {
    val comparator = when (sortProperty) {
        Property.UUID.name -> compareBy<NamedDeviceLocation> { it.deviceLocation.uuid.toString() }
        Property.CREATED_AT.name -> compareBy { it.deviceLocation.createdAt }
        Property.MODIFIED_AT.name -> compareBy { it.deviceLocation.modifiedAt }
        Property.DELETED_AT.name -> compareBy { it.deviceLocation.deletedAt }
        Property.USER_UUID.name -> compareBy { it.deviceLocation.userUuid.toString() }
        Property.USER_NAME.name -> compareBy { it.userName }
        Property.PROVIDER.name -> compareBy { it.deviceLocation.provider }
        Property.FIX_TIME.name -> compareBy { it.deviceLocation.fixTime }
        Property.DEVICE_TIME.name -> compareBy { it.deviceLocation.deviceTime }
        Property.COORDINATES.name -> compareBy({ it.deviceLocation.latitude }, { it.deviceLocation.longitude })
        Property.ALTITUDE.name -> compareBy { it.deviceLocation.altitude }
        Property.ACCURACY.name -> compareBy { it.deviceLocation.accuracy }
        Property.BEARING.name -> compareBy { it.deviceLocation.bearing }
        Property.SPEED.name -> compareBy { it.deviceLocation.speed }
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/**
 * Gets the device location properties named in this list.
 *
 * @return The [Property] values whose names are in this list.
 */
internal fun List<String>.toDeviceLocationProperties(): ImmutableSet<Property> = Property.entries.filter { it.name in this }.toImmutableSet()

/** The translation key of the device location field's label. */
private val Property.translationKey: String
    get() = when (this) {
        Property.UUID -> "device_location_uuid"
        Property.CREATED_AT -> "device_location_created_at"
        Property.MODIFIED_AT -> "device_location_modified_at"
        Property.DELETED_AT -> "device_location_deleted_at"
        Property.USER_UUID -> "device_location_user_uuid"
        Property.USER_NAME -> "device_location_user_name"
        Property.PROVIDER -> "device_location_provider"
        Property.FIX_TIME -> "device_location_fix_time"
        Property.DEVICE_TIME -> "device_location_device_time"
        Property.COORDINATES -> "device_location_coordinates"
        Property.ALTITUDE -> "device_location_altitude"
        Property.ACCURACY -> "device_location_accuracy"
        Property.BEARING -> "device_location_bearing"
        Property.SPEED -> "device_location_speed"
    }
