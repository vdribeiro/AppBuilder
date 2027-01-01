package com.app.builder.ui.feature.file

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.file.FileMetadata.Property
import com.app.builder.domain.file.toReadableSize
import com.app.builder.domain.user.User
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.lifecycle.hostViewModel

/** The file properties by key, labeled by their translation keys. */
internal val fileProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The file properties shown by default. */
internal val fileVisibleProperties = listOf(
    Property.MODIFIED_AT,
    Property.NAME,
    Property.CONTENT_TYPE,
    Property.SIZE,
    Property.USER_NAME,
).map { it.name }

/**
 * Gets the file filters store shared by the navigation host, creating it on first use.
 *
 * @return The file filters store.
 */
@Composable
internal fun fileFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(actionBarFile = AppFile.filePreferences)) {
    FiltersStore.get(
        properties = fileProperties,
        actionBarFile = AppFile.filePreferences,
        sortProperty = Property.MODIFIED_AT.name,
        sortAscending = false,
        showMineToggle = true,
        visibleProperties = fileVisibleProperties
    )
}

/**
 * Converts each file into a [FileItem] with the name of its owner, looked up in [users] and [currentUser].
 *
 * @param users The known users.
 * @param currentUser The current user, or `null` when there is none.
 * @return The file items with the names of their owners.
 */
internal fun List<FileMetadata>.named(users: List<User>, currentUser: User?): List<FileItem> {
    val names = (users + listOfNotNull(currentUser)).associate { it.uuid to it.name }
    return map { it.toFileItem(userName = names[it.userUuid]) }
}

/**
 * Converts this file into a [FileItem], with its size formatted.
 *
 * @param userName The name of the owner, or `null` when the owner is unknown.
 * @return The file item.
 */
internal fun FileMetadata.toFileItem(userName: String?): FileItem = FileItem(file = this, size = size?.toReadableSize(), userName = userName)

/**
 * Keeps the files matching [actionBarData]: only those of [userUuid] while they are the only ones shown, leaves out the deleted ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The file filters.
 * @param userUuid The UUID of the current user, or `null` when there is none.
 * @return The matching files, sorted.
 */
internal fun List<FileItem>.filtered(actionBarData: ActionBarFile.Data, userUuid: Uuid? = null): List<FileItem> {
    val comparator = fileComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { !actionBarData.showMine || it.file.userUuid == userUuid }
        .filter { actionBarData.showDeleted || it.file.deletedAt == null }
        .filter { it.matchesSearch(search = actionBarData.search, searchableProperties = actionBarData.searchableProperties) }
        .let { if (comparator == null) it else it.sortedWith(comparator = comparator) }
}

/**
 * Checks whether this file's searchable properties contain the given [search] text.
 *
 * @param search Search text to look for; an empty or blank value always matches.
 * @param searchableProperties Names of the [Property] values to search within.
 * @return `true` if any of the searchable properties contains [search], ignoring case.
 */
private fun FileItem.matchesSearch(search: String, searchableProperties: List<String>): Boolean {
    return search.isBlank() || searchableProperties.any { property ->
        when (property) {
            Property.UUID.name -> file.uuid.toString()
            Property.NAME.name -> file.name
            Property.CONTENT_TYPE.name -> file.contentType
            Property.SIZE.name -> size
            Property.USER_UUID.name -> file.userUuid.toString()
            Property.USER_NAME.name -> userName
            Property.CREATED_AT.name -> file.createdAt.toString()
            Property.MODIFIED_AT.name -> file.modifiedAt.toString()
            Property.DELETED_AT.name -> file.deletedAt?.toString()
            else -> null
        }?.contains(other = search, ignoreCase = true) == true
    }
}

/**
 * Builds a comparator for the given [sortProperty], reversed when [sortAscending] is `false`.
 *
 * @param sortProperty Name of the [FileMetadata.Property] to sort by.
 * @param sortAscending Whether the comparator should sort in ascending order.
 * @return Comparator for the given property, or `null` if it doesn't match a known [FileMetadata.Property].
 */
private fun fileComparator(sortProperty: String, sortAscending: Boolean): Comparator<FileItem>? {
    val comparator = when (sortProperty) {
        Property.UUID.name -> compareBy<FileItem> { it.file.uuid.toString() }
        Property.CREATED_AT.name -> compareBy { it.file.createdAt }
        Property.MODIFIED_AT.name -> compareBy { it.file.modifiedAt }
        Property.DELETED_AT.name -> compareBy { it.file.deletedAt }
        Property.NAME.name -> compareBy { it.file.name }
        Property.CONTENT_TYPE.name -> compareBy { it.file.contentType }
        Property.SIZE.name -> compareBy { it.file.size }
        Property.PUBLIC.name -> compareBy { it.file.public }
        Property.USER_UUID.name -> compareBy { it.file.userUuid.toString() }
        Property.USER_NAME.name -> compareBy { it.userName }
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/**
 * Gets the file properties named in this list.
 *
 * @return The [Property] values whose names are in this list.
 */
internal fun List<String>.toFileProperties(): ImmutableSet<Property> = Property.entries.filter { it.name in this }.toImmutableSet()

/** The translation key of the file field's label. */
private val Property.translationKey: String
    get() = when (this) {
        Property.UUID -> "file_uuid"
        Property.CREATED_AT -> "file_created_at"
        Property.MODIFIED_AT -> "file_modified_at"
        Property.DELETED_AT -> "file_deleted_at"
        Property.NAME -> "file_name"
        Property.CONTENT_TYPE -> "file_content_type"
        Property.SIZE -> "file_size"
        Property.PUBLIC -> "file_public"
        Property.USER_UUID -> "file_user_uuid"
        Property.USER_NAME -> "file_user_name"
    }
