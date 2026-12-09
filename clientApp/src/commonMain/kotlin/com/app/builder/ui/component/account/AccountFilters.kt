package com.app.builder.ui.component.account

import kotlinx.collections.immutable.toImmutableMap
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.Account
import com.app.builder.domain.Account.Property
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.component.list.AccountItem
import com.app.builder.ui.lifecycle.hostViewModel

/** The account properties by key, labelled by their translation keys. */
internal val accountProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The account properties shown by default. */
internal val accountVisibleProperties = listOf(
    Property.USERNAME,
).map { it.name }

/**
 * Gets the account filters store shared by the navigation host, creating it on first use.
 *
 * @return The account filters store.
 */
@Composable
internal fun accountFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(storageFile = AppFile.AccountPreferences)) {
    FiltersStore.get(
        properties = accountProperties,
        storageFile = AppFile.AccountPreferences,
        sortProperty = Property.USERNAME.name,
        sortAscending = true,
        visibleProperties = accountVisibleProperties
    )
}

/**
 * Keeps the accounts matching [actionBarData]: leaves out the disabled ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The account filters.
 * @return The matching accounts, sorted.
 */
internal fun List<Account>.filtered(actionBarData: AppFile.ActionBarData): List<Account> {
    val comparator = accountComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { actionBarData.showDeleted || it.deletedAt == null }
        .filter { it.matchesSearch(search = actionBarData.search, searchableProperties = actionBarData.searchableProperties) }
        .let { if (comparator == null) it else it.sortedWith(comparator = comparator) }
}

/**
 * Checks whether this account's searchable properties contain the given [search] text.
 *
 * @param search Search text to look for; an empty or blank value always matches.
 * @param searchableProperties Names of the [Property] values to search within.
 * @return `true` if any of the searchable properties contains [search], ignoring case.
 */
private fun Account.matchesSearch(search: String, searchableProperties: List<String>): Boolean {
    return search.isBlank() || searchableProperties.any { property ->
        when (property) {
            Property.USER_UUID.name -> userUuid.toString()
            Property.USERNAME.name -> username
            Property.MODIFIED_AT.name -> modifiedAt.toString()
            Property.DELETED_AT.name -> deletedAt?.toString()
            else -> null
        }?.contains(other = search, ignoreCase = true) == true
    }
}

/**
 * Builds a comparator for the given [sortProperty], reversed when [sortAscending] is `false`.
 *
 * @param sortProperty Name of the [Account.Property] to sort by.
 * @param sortAscending Whether the comparator should sort in ascending order.
 * @return Comparator for the given property, or `null` if it doesn't match a known [Account.Property].
 */
private fun accountComparator(sortProperty: String, sortAscending: Boolean): Comparator<Account>? {
    val comparator = when (sortProperty) {
        Property.USER_UUID.name -> compareBy<Account> { it.userUuid.toString() }
        Property.MODIFIED_AT.name -> compareBy { it.modifiedAt }
        Property.DELETED_AT.name -> compareBy { it.deletedAt }
        Property.USERNAME.name -> compareBy { it.username }
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/**
 * Converts this account into an [AccountItem], including only the properties named in [visibilityProperties].
 *
 * @param visibilityProperties Names of the [Property] values that should be visible on the item.
 * @param selectedUuid User UUID of the selected account.
 * @return Account item with hidden properties set to `null`.
 */
internal fun Account.toAccountItem(visibilityProperties: List<String>, selectedUuid: String?): AccountItem = AccountItem(
    userUuid = userUuid.toString(),
    selected = userUuid.toString() == selectedUuid,
    deleted = deletedAt != null,
    userUuidVisible = Property.USER_UUID.name in visibilityProperties,
    modifiedAt = modifiedAt.takeIf { Property.MODIFIED_AT.name in visibilityProperties }?.toString(),
    deletedAt = deletedAt.takeIf { Property.DELETED_AT.name in visibilityProperties }?.toString(),
    username = username.takeIf { Property.USERNAME.name in visibilityProperties }
)
