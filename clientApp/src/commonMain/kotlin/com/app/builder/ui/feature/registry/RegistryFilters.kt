package com.app.builder.ui.feature.registry

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.toImmutableMap
import kotlinx.collections.immutable.toImmutableSet
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import androidx.compose.runtime.Composable
import com.app.builder.data.serializer.encode
import com.app.builder.data.serializer.json
import com.app.builder.data.serializer.prettyJson
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.ActionBarFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.gateway.registry.AccountEvent
import com.app.builder.domain.gateway.registry.RegistryEntry
import com.app.builder.domain.gateway.registry.accountEvent
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.registry.Registry.Property
import com.app.builder.ui.component.filters.FiltersStore
import com.app.builder.ui.lifecycle.hostViewModel

/** The registry properties by key, labeled by their translation keys. */
internal val registryProperties = Property.entries.associate { entry -> entry.name to entry.translationKey }.toImmutableMap()

/** The registry properties shown by default. */
internal val registryVisibleProperties = listOf(
    Property.REQUEST_TYPE,
    Property.REQUEST_UTC,
    Property.USER_NAME,
    Property.ENTITY_TYPE,
    Property.ITEM,
).map { it.name }

/**
 * Gets the registry filters store shared by the navigation host, creating it on first use.
 *
 * @return The registry filters store.
 */
@Composable
internal fun registryFiltersStore(): FiltersStore = hostViewModel(key = FiltersStore.key(actionBarFile = AppFile.registryPreferences)) {
    FiltersStore.get(
        properties = registryProperties,
        actionBarFile = AppFile.registryPreferences,
        sortProperty = Property.REQUEST_UTC.name,
        sortAscending = false,
        showMineToggle = true,
        showDeletedToggle = false,
        visibleProperties = registryVisibleProperties
    )
}

/**
 * Gets the registry properties named in this list.
 *
 * @return The [Property] values whose names are in this list.
 */
internal fun List<String>.toRegistryProperties(): ImmutableSet<Property> = Property.entries.filter { it.name in this }.toImmutableSet()

/**
 * Converts this registry entry into a [RegistryItem], reading the action, the item name and the item time from the payload.
 * The action is the [AccountEvent] of an account registry, or else the [Registry.Change] of the write,
 * or else a delete when a `POST` carries a payload with a `deletedAt` value, or else the request type.
 * The item name is the title of a task or notification, the username of an account, the key of a translation, the identifier of a registered code,
 * or the name of a user, role, building, equipment, material or file.
 * The item time is the time of a time punch or the fix time of a device location.
 * The device is the brand, model, operating system and operating system version that have a value, joined by spaces.
 *
 * @param indented Whether a JSON payload is shown over several indented lines.
 * @return The registry item.
 */
internal fun RegistryEntry.toRegistryItem(indented: Boolean = false): RegistryItem {
    val element: JsonElement? = registry.payload?.let { runCatching { json.parseToJsonElement(string = it) }.getOrNull() }
    val body = element as? JsonObject
    val deletedAt = body?.get(key = "deletedAt")
    val event = registry.accountEvent
    val deleted = registry.requestType.equals(other = "POST", ignoreCase = true) && deletedAt != null && deletedAt !is JsonNull
    val kind = when {
        event != null -> event.kind
        else -> when (registry.change) {
            Registry.Change.CREATED -> RegistryReportKind.CREATED
            Registry.Change.UPDATED -> RegistryReportKind.UPDATED
            Registry.Change.DELETED -> RegistryReportKind.DELETED
            Registry.Change.RESTORED -> RegistryReportKind.RESTORED
            null -> when {
                deleted -> RegistryReportKind.DELETED
                registry.requestType.equals(other = "POST", ignoreCase = true) -> RegistryReportKind.SAVED
                registry.requestType.equals(other = "GET", ignoreCase = true) -> RegistryReportKind.VIEWED
                else -> RegistryReportKind.OTHER
            }
        }
    }
    val actionKey = when {
        event != null -> event.translationKey
        else -> when (registry.change) {
            Registry.Change.CREATED -> "registry_request_type_create"
            Registry.Change.UPDATED -> "registry_request_type_update"
            Registry.Change.DELETED -> "registry_request_type_delete"
            Registry.Change.RESTORED -> "registry_request_type_restore"
            null -> if (deleted) "registry_request_type_delete" else requestTypeTranslationKey(requestType = registry.requestType)
        }
    }
    val nameKey = when (registry.entityType) {
        EntityType.TASK, EntityType.NOTIFICATION -> "title"
        EntityType.ACCOUNT -> "username"
        EntityType.TRANSLATION -> "key"
        EntityType.REGISTERED_CODE -> "identifier"
        EntityType.USER,
        EntityType.ROLE,
        EntityType.BUILDING,
        EntityType.EQUIPMENT,
        EntityType.MATERIAL,
        EntityType.FILE -> "name"

        else -> null
    }
    val timeKey = when (registry.entityType) {
        EntityType.TIME_PUNCH -> "time"
        EntityType.DEVICE_LOCATION -> "fixTime"
        else -> null
    }
    return RegistryItem(
        registry = registry,
        userName = userName,
        itemName = nameKey?.let { (body?.get(key = it) as? JsonPrimitive)?.contentOrNull }?.takeIf { it.isNotBlank() },
        itemTime = timeKey?.let { (body?.get(key = it) as? JsonPrimitive)?.contentOrNull }?.let { runCatching { Instant.parse(input = it) }.getOrNull() },
        actionKey = actionKey,
        kind = kind,
        payload = if (indented && element != null) encode(jsonSerializer = prettyJson, value = element) ?: registry.payload else registry.payload,
        device = listOf(registry.brand, registry.model, registry.os.toString(), registry.osVersion)
            .filter { it.isNotEmpty() }
            .joinToString(separator = " ")
            .takeIf { it.isNotEmpty() },
    )
}

/** The kind of the registry of this event. */
private val AccountEvent.kind: RegistryReportKind
    get() = when (this) {
        AccountEvent.PASSWORD_LOGIN, AccountEvent.TAG_LOGIN, AccountEvent.TAG_LOGIN_OUT_OF_PLACE, AccountEvent.TAG_LOGIN_LOCATION_UNKNOWN -> RegistryReportKind.LOGIN
        AccountEvent.LOGOUT -> RegistryReportKind.LOGOUT
        AccountEvent.PASSWORD_CHANGED, AccountEvent.PASSWORD_SET, AccountEvent.PASSWORD_RESET -> RegistryReportKind.PASSWORD
        AccountEvent.PIN_SET, AccountEvent.PIN_REMOVED, AccountEvent.PIN_RESET -> RegistryReportKind.PIN
        AccountEvent.TAG_CREATED, AccountEvent.TAG_REMOVED -> RegistryReportKind.TAG
    }

/**
 * Keeps the registries matching [actionBarData]: only those of [userUuid] while they are the only ones shown, those matching the search, sorted.
 *
 * @param actionBarData The registry filters.
 * @param userUuid The UUID of the current user, or `null` when there is none.
 * @return The matching registries, sorted.
 */
internal fun List<RegistryItem>.filtered(actionBarData: ActionBarFile.Data, userUuid: Uuid? = null): List<RegistryItem> {
    val comparator = registryComparator(sortProperty = actionBarData.sortProperty, sortAscending = actionBarData.sortAscending)
    return filter { !actionBarData.showMine || it.registry.userUuid == userUuid }
        .filter { it.matchesSearch(search = actionBarData.search, searchableProperties = actionBarData.searchableProperties) }
        .let { if (comparator == null) it else it.sortedWith(comparator = comparator) }
}

/**
 * Gets the text of the given [property].
 *
 * @param property Name of the [Property] to read.
 * @return The property's text, or `null` if it's unset or doesn't match a known [Property].
 */
private fun RegistryItem.text(property: String): String? = when (property) {
    Property.REQUEST_UUID.name -> registry.requestUuid.toString()
    Property.REQUEST_TYPE.name -> registry.requestType
    Property.REQUEST_UTC.name -> registry.requestUtc.toString()
    Property.REQUEST_SENT_UTC.name -> registry.requestSentUtc.toString()
    Property.USER_UUID.name -> registry.userUuid.toString()
    Property.USER_NAME.name -> userName
    Property.APP_VERSION.name -> registry.appVersion
    Property.DEVICE.name -> device
    Property.DEVICE_UUID.name -> registry.deviceUuid.toString()
    Property.ENTITY_UUID.name -> registry.entityUuid?.toString()
    Property.ENTITY_TYPE.name -> registry.entityType?.name
    Property.ITEM.name -> itemName ?: itemTime?.toString()
    Property.PAYLOAD.name -> registry.payload
    else -> null
}

/**
 * Checks whether this registry's searchable properties contain the given [search] text.
 *
 * @param search Search text to look for; an empty or blank value always matches.
 * @param searchableProperties Names of the [Property] values to search within.
 * @return `true` if any of the searchable properties contains [search], ignoring case.
 */
private fun RegistryItem.matchesSearch(search: String, searchableProperties: List<String>): Boolean {
    return search.isBlank() || searchableProperties.any { property ->
        text(property = property)?.contains(other = search, ignoreCase = true) == true
    }
}

/**
 * Builds a comparator for the given [sortProperty], reversed when [sortAscending] is `false`.
 *
 * @param sortProperty Name of the [Property] to sort by.
 * @param sortAscending Whether the comparator should sort in ascending order.
 * @return Comparator for the given property, or `null` if it doesn't match a known [Property].
 */
private fun registryComparator(sortProperty: String, sortAscending: Boolean): Comparator<RegistryItem>? {
    val comparator = when (sortProperty) {
        Property.REQUEST_UTC.name -> compareBy<RegistryItem> { it.registry.requestUtc }
        Property.REQUEST_SENT_UTC.name -> compareBy { it.registry.requestSentUtc }
        in registryProperties.keys -> compareBy { it.text(property = sortProperty) }
        else -> return null
    }
    return if (sortAscending) comparator else comparator.reversed()
}

/** The translation key of the registry field's label. */
private val Property.translationKey: String
    get() = when (this) {
        Property.REQUEST_UUID -> "registry_request_uuid"
        Property.REQUEST_TYPE -> "registry_request_type"
        Property.REQUEST_UTC -> "registry_request_utc"
        Property.REQUEST_SENT_UTC -> "registry_request_sent_utc"
        Property.USER_UUID -> "registry_user_uuid"
        Property.USER_NAME -> "registry_user_name"
        Property.APP_VERSION -> "registry_app_version"
        Property.DEVICE -> "registry_device"
        Property.DEVICE_UUID -> "registry_device_uuid"
        Property.ENTITY_UUID -> "registry_entity_uuid"
        Property.ENTITY_TYPE -> "registry_entity_type"
        Property.ITEM -> "registry_item"
        Property.PAYLOAD -> "registry_payload"
    }

/** The translation key of the event's label. */
private val AccountEvent.translationKey: String
    get() = when (this) {
        AccountEvent.PASSWORD_LOGIN -> "report_registry_event_password_login"
        AccountEvent.TAG_LOGIN -> "report_registry_event_tag_login"
        AccountEvent.TAG_LOGIN_OUT_OF_PLACE -> "report_registry_event_tag_login_out_of_place"
        AccountEvent.TAG_LOGIN_LOCATION_UNKNOWN -> "report_registry_event_tag_login_location_unknown"
        AccountEvent.LOGOUT -> "report_registry_event_logout"
        AccountEvent.PASSWORD_CHANGED -> "report_registry_event_password_changed"
        AccountEvent.PASSWORD_SET -> "report_registry_event_password_set"
        AccountEvent.PASSWORD_RESET -> "report_registry_event_password_reset"
        AccountEvent.PIN_SET -> "report_registry_event_pin_set"
        AccountEvent.PIN_REMOVED -> "report_registry_event_pin_removed"
        AccountEvent.PIN_RESET -> "report_registry_event_pin_reset"
        AccountEvent.TAG_CREATED -> "report_registry_event_tag_created"
        AccountEvent.TAG_REMOVED -> "report_registry_event_tag_removed"
    }
