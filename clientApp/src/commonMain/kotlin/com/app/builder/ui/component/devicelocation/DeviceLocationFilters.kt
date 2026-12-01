package com.app.builder.ui.component.devicelocation

import kotlin.math.round
import kotlinx.collections.immutable.toImmutableMap
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.DeviceLocation
import com.app.builder.domain.DeviceLocation.Property
import com.app.builder.domain.User
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.component.list.DeviceLocationItem
import com.app.builder.ui.lifecycle.hostViewModel

/** The device location properties by key, labeled by their translation keys. */
internal val deviceLocationProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The device location properties shown by default. */
internal val deviceLocationVisibleProperties = listOf(
    Property.USER_NAME,
    Property.DEVICE_TIME,
    Property.LATITUDE,
    Property.LONGITUDE,
).map { it.name }

/**
 * Gets the device location filters store shared by the navigation host, creating it on first use.
 *
 * @return The device location filters store.
 */
@Composable
internal fun deviceLocationFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(storageFile = AppFile.DeviceLocationPreferences)) {
    FiltersStore.get(
        properties = deviceLocationProperties,
        storageFile = AppFile.DeviceLocationPreferences,
        sortProperty = Property.DEVICE_TIME.name,
        sortAscending = false,
        visibleProperties = deviceLocationVisibleProperties
    )
}

/**
 * The default device location filters, the same [deviceLocationFiltersStore] starts with.
 */
internal val deviceLocationFilterDefaults: AppFile.ActionBarData = AppFile.ActionBarData(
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
 * Keeps the device locations matching [actionBarData]: leaves out the deleted ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The device location filters.
 * @return The matching device locations, sorted.
 */
internal fun List<NamedDeviceLocation>.filtered(actionBarData: AppFile.ActionBarData): List<NamedDeviceLocation> {
    val comparator = deviceLocationComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { actionBarData.showDeleted || it.deviceLocation.deletedAt == null }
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
            Property.MODIFIED_AT.name -> deviceLocation.modifiedAt.toString()
            Property.DELETED_AT.name -> deviceLocation.deletedAt?.toString()
            Property.USER_UUID.name -> deviceLocation.userUuid.toString()
            Property.USER_NAME.name -> userName
            Property.PROVIDER.name -> deviceLocation.provider
            Property.FIX_TIME.name -> deviceLocation.fixTime.toString()
            Property.DEVICE_TIME.name -> deviceLocation.deviceTime.toString()
            Property.LATITUDE.name -> deviceLocation.latitude.toString()
            Property.LONGITUDE.name -> deviceLocation.longitude.toString()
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
        Property.MODIFIED_AT.name -> compareBy { it.deviceLocation.modifiedAt }
        Property.DELETED_AT.name -> compareBy { it.deviceLocation.deletedAt }
        Property.USER_UUID.name -> compareBy { it.deviceLocation.userUuid.toString() }
        Property.USER_NAME.name -> compareBy { it.userName }
        Property.PROVIDER.name -> compareBy { it.deviceLocation.provider }
        Property.FIX_TIME.name -> compareBy { it.deviceLocation.fixTime }
        Property.DEVICE_TIME.name -> compareBy { it.deviceLocation.deviceTime }
        Property.LATITUDE.name -> compareBy { it.deviceLocation.latitude }
        Property.LONGITUDE.name -> compareBy { it.deviceLocation.longitude }
        Property.ALTITUDE.name -> compareBy { it.deviceLocation.altitude }
        Property.ACCURACY.name -> compareBy { it.deviceLocation.accuracy }
        Property.BEARING.name -> compareBy { it.deviceLocation.bearing }
        Property.SPEED.name -> compareBy { it.deviceLocation.speed }
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/**
 * Converts this device location into a [DeviceLocationItem], including only the properties named in [visibilityProperties].
 *
 * @param visibilityProperties Names of the [Property] values that should be visible on the item.
 * @param selectedUuid UUID of the selected device location.
 * @return Device location item with hidden properties set to `null`.
 */
internal fun NamedDeviceLocation.toDeviceLocationItem(visibilityProperties: List<String>, selectedUuid: String?): DeviceLocationItem = DeviceLocationItem(
    uuid = deviceLocation.uuid.toString(),
    selected = deviceLocation.uuid.toString() == selectedUuid,
    deleted = deviceLocation.deletedAt != null,
    uuidVisible = Property.UUID.name in visibilityProperties,
    modifiedAt = deviceLocation.modifiedAt.takeIf { Property.MODIFIED_AT.name in visibilityProperties }?.toString(),
    deletedAt = deviceLocation.deletedAt.takeIf { Property.DELETED_AT.name in visibilityProperties }?.toString(),
    userUuid = deviceLocation.userUuid.takeIf { Property.USER_UUID.name in visibilityProperties }?.toString(),
    userName = userName.takeIf { Property.USER_NAME.name in visibilityProperties },
    provider = deviceLocation.provider.takeIf { Property.PROVIDER.name in visibilityProperties },
    fixTime = deviceLocation.fixTime.takeIf { Property.FIX_TIME.name in visibilityProperties }?.toString(),
    deviceTime = deviceLocation.deviceTime.takeIf { Property.DEVICE_TIME.name in visibilityProperties }?.toString(),
    latitude = deviceLocation.latitude.takeIf { Property.LATITUDE.name in visibilityProperties }?.toString(),
    longitude = deviceLocation.longitude.takeIf { Property.LONGITUDE.name in visibilityProperties }?.toString(),
    altitude = deviceLocation.altitude.takeIf { Property.ALTITUDE.name in visibilityProperties }?.rounded(),
    accuracy = deviceLocation.accuracy.takeIf { Property.ACCURACY.name in visibilityProperties }?.rounded(),
    bearing = deviceLocation.bearing.takeIf { Property.BEARING.name in visibilityProperties }?.rounded(),
    speed = deviceLocation.speed.takeIf { Property.SPEED.name in visibilityProperties }?.rounded()
)

/**
 * Rounds this value to one decimal place.
 *
 * @return This value rounded to one decimal place, as text.
 */
internal fun Double.rounded(): String = (round(x = this * 10.0) / 10.0).toString()
