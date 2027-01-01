package com.app.builder.ui.feature.task

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import androidx.compose.runtime.Composable
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.task.Task
import com.app.builder.domain.task.Task.Property
import com.app.builder.domain.user.User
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
    Property.USER_NAME,
).map { it.name }

/**
 * Gets the task filters store shared by the navigation host, creating it on first use.
 *
 * @return The task filters store.
 */
@Composable
internal fun taskFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(actionBarFile = AppFile.taskPreferences)) {
    FiltersStore.get(
        properties = taskProperties,
        actionBarFile = AppFile.taskPreferences,
        sortProperty = Property.MODIFIED_AT.name,
        sortAscending = false,
        showMineToggle = true,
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
 * Converts each task into a [TaskItem] with the name of its user, looked up in [users] and [currentUser].
 *
 * @param users The known users.
 * @param currentUser The current user, or `null` when there is none.
 * @return The task items with the names of their users.
 */
internal fun List<Task>.named(users: List<User>, currentUser: User?): List<TaskItem> {
    val names = (users + listOfNotNull(currentUser)).associate { it.uuid to it.name }
    return map { TaskItem(task = it, userName = names[it.userUuid]) }
}

/**
 * Keeps the tasks matching [actionBarData]: only those of [userUuid] while they are the only ones shown, leaves out the deleted ones unless they are shown, keeps those matching the search, and sorts them.
 *
 * @param actionBarData The task filters.
 * @param userUuid The UUID of the current user, or `null` when there is none.
 * @return The matching tasks, sorted.
 */
internal fun List<TaskItem>.filtered(actionBarData: ActionBarFile.Data, userUuid: Uuid? = null): List<TaskItem> {
    val comparator = taskComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { !actionBarData.showMine || it.task.userUuid == userUuid }
        .filter { actionBarData.showDeleted || it.task.deletedAt == null }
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
private fun TaskItem.matchesSearch(search: String, searchableProperties: List<String>): Boolean {
    return search.isBlank() || searchableProperties.any { property ->
        when (property) {
            Property.UUID.name -> task.uuid.toString()
            Property.TITLE.name -> task.title
            Property.DESCRIPTION.name -> task.description
            Property.USER_UUID.name -> task.userUuid.toString()
            Property.USER_NAME.name -> userName
            Property.CREATED_AT.name -> task.createdAt.toString()
            Property.MODIFIED_AT.name -> task.modifiedAt.toString()
            Property.DELETED_AT.name -> task.deletedAt?.toString()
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
private fun taskComparator(sortProperty: String, sortAscending: Boolean): Comparator<TaskItem>? {
    val comparator = when (sortProperty) {
        Property.UUID.name -> compareBy<TaskItem> { it.task.uuid.toString() }
        Property.CREATED_AT.name -> compareBy { it.task.createdAt }
        Property.MODIFIED_AT.name -> compareBy { it.task.modifiedAt }
        Property.DELETED_AT.name -> compareBy { it.task.deletedAt }
        Property.TITLE.name -> compareBy { it.task.title }
        Property.DESCRIPTION.name -> compareBy { it.task.description }
        Property.USER_UUID.name -> compareBy { it.task.userUuid.toString() }
        Property.USER_NAME.name -> compareBy { it.userName }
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

/** The translation key of the task field's label. */
private val Property.translationKey: String
    get() = when (this) {
        Property.UUID -> "task_uuid"
        Property.CREATED_AT -> "task_created_at"
        Property.MODIFIED_AT -> "task_modified_at"
        Property.DELETED_AT -> "task_deleted_at"
        Property.TITLE -> "task_title"
        Property.DESCRIPTION -> "task_description"
        Property.STATE -> "task_state"
        Property.USER_UUID -> "task_user_uuid"
        Property.USER_NAME -> "task_user_name"
    }
