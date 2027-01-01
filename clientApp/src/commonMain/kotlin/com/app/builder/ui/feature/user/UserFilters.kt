package com.app.builder.ui.feature.user

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.account.Account
import com.app.builder.domain.user.User
import com.app.builder.domain.user.User.Property
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.core.image.Image
import com.app.builder.ui.lifecycle.hostViewModel

/** The user properties by key, labelled by their translation keys. */
internal val userProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The user properties shown by default. */
internal val userVisibleProperties = listOf(
    Property.NAME,
    Property.AVATAR,
    Property.ACCOUNT,
).map { it.name }

/**
 * Gets the user filters store shared by the navigation host, creating it on first use.
 *
 * @return The user filters store.
 */
@Composable
internal fun userFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(actionBarFile = AppFile.userPreferences)) {
    FiltersStore.get(
        properties = userProperties,
        actionBarFile = AppFile.userPreferences,
        sortProperty = Property.NAME.name,
        sortAscending = true,
        showMineToggle = true,
        visibleProperties = userVisibleProperties
    )
}

/**
 * The default user filters, the same [userFiltersStore] starts with.
 */
internal val userFilterDefaults: ActionBarFile.Data = ActionBarFile.Data(
    searchableProperties = userProperties.keys.toList(),
    sortAscending = true,
    sortProperty = Property.NAME.name,
    visibleProperties = userVisibleProperties,
)

/**
 * Keeps the users matching [actionBarData]: only the user with [userUuid] while it is the only one shown, leaves out the deleted ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The user filters.
 * @param accounts The accounts of the users, by the UUID of their user.
 * @param userUuid The UUID of the current user, or `null` when there is none.
 * @return The matching users, sorted.
 */
internal fun List<User>.filtered(actionBarData: ActionBarFile.Data, accounts: Map<Uuid, Account> = emptyMap(), userUuid: Uuid? = null): List<User> {
    val comparator = userComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending, accounts = accounts)
    return filter { !actionBarData.showMine || it.uuid == userUuid }
        .filter { actionBarData.showDeleted || it.deletedAt == null }
        .filter { it.matchesSearch(search = actionBarData.search, searchableProperties = actionBarData.searchableProperties, account = accounts[it.uuid]) }
        .let { if (comparator == null) it else it.sortedWith(comparator = comparator) }
}

/**
 * Checks whether this user's searchable properties contain the given [search] text.
 *
 * @param search Search text to look for; an empty or blank value always matches.
 * @param searchableProperties Names of the [Property] values to search within.
 * @param account The account of this user, searched by its username, or `null` when it has none.
 * @return `true` if any of the searchable properties contains [search], ignoring case.
 */
private fun User.matchesSearch(search: String, searchableProperties: List<String>, account: Account?): Boolean {
    return search.isBlank() || searchableProperties.any { property ->
        when (property) {
            Property.UUID.name -> uuid.toString()
            Property.NAME.name -> name
            Property.ACCOUNT.name -> account?.username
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
 * @param sortProperty Name of the [User.Property] to sort by.
 * @param sortAscending Whether the comparator should sort in ascending order.
 * @param accounts The accounts of the users, by the UUID of their user, sorted by their username.
 * @return Comparator for the given property, or `null` if it doesn't match a known [User.Property].
 */
private fun userComparator(sortProperty: String, sortAscending: Boolean, accounts: Map<Uuid, Account>): Comparator<User>? {
    val comparator = when (sortProperty) {
        Property.UUID.name -> compareBy<User> { it.uuid.toString() }
        Property.CREATED_AT.name -> compareBy { it.createdAt }
        Property.MODIFIED_AT.name -> compareBy { it.modifiedAt }
        Property.DELETED_AT.name -> compareBy { it.deletedAt }
        Property.NAME.name -> compareBy { it.name }
        Property.AVATAR.name -> compareBy { it.avatar != null }
        Property.ACCOUNT.name -> compareBy { accounts[it.uuid]?.username }
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/**
 * Gets the user properties named in this list.
 *
 * @return The [Property] values whose names are in this list.
 */
internal fun List<String>.toUserProperties(): ImmutableSet<Property> = Property.entries.filter { it.name in this }.toImmutableSet()

/**
 * Wraps this user in a [UserItem], with whether [account] is active and the image at the avatar URL of the user.
 *
 * @param account The account of this user, or `null` when it has none.
 * @return The user item.
 */
internal fun User.toUserItem(account: Account? = null): UserItem = UserItem(
    user = this,
    account = account?.let { it.deletedAt == null },
    avatar = avatar?.let { Image(url = it) }
)

/** The translation key of the user field's label. */
private val Property.translationKey: String
    get() = when (this) {
        Property.UUID -> "user_uuid"
        Property.CREATED_AT -> "user_created_at"
        Property.MODIFIED_AT -> "user_modified_at"
        Property.DELETED_AT -> "user_deleted_at"
        Property.NAME -> "user_name"
        Property.AVATAR -> "user_avatar"
        Property.ACCOUNT -> "user_account"
    }
