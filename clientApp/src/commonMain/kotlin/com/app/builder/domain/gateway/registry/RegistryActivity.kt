package com.app.builder.domain.gateway.registry

import kotlin.time.Instant
import kotlin.uuid.Uuid
import com.app.builder.domain.EntityType
import com.app.builder.domain.registry.Registry

/**
 * What a registry of an account tells happened to it, when its payload is not the account itself.
 *
 * @property payload The payload of the registries of the event.
 */
enum class AccountEvent(val payload: String) {
    /** A login with the password. */
    PASSWORD_LOGIN(payload = "login"),
    /** A login with a tag. */
    TAG_LOGIN(payload = "tag_login"),
    /** A login with a tag read away from the place it is registered in. */
    TAG_LOGIN_OUT_OF_PLACE(payload = "tag_login_out_of_place"),
    /** A login with a tag registered in a place, read by a device whose location is unknown. */
    TAG_LOGIN_LOCATION_UNKNOWN(payload = "tag_login_location_unknown"),
    /** A logout. */
    LOGOUT(payload = "logout"),
    /** The password was changed by its user. */
    PASSWORD_CHANGED(payload = "change_password"),
    /** A temporary password was replaced by its user. */
    PASSWORD_SET(payload = "set_password"),
    /** The password was replaced with a temporary one by another user. */
    PASSWORD_RESET(payload = "reset_password"),
    /** The PIN was set or changed by its user. */
    PIN_SET(payload = "set_pin"),
    /** The PIN was removed by its user. */
    PIN_REMOVED(payload = "remove_pin"),
    /** The PIN was replaced with a temporary one by another user. */
    PIN_RESET(payload = "reset_pin"),
    /** The login tag was created or replaced. */
    TAG_CREATED(payload = "create_tag"),
    /** The login tag was removed. */
    TAG_REMOVED(payload = "remove_tag");

    /** Whether the event is a login, with the password or with a tag. */
    val login: Boolean
        get() = this == PASSWORD_LOGIN || this == TAG_LOGIN || tagWarning

    /** Whether the event is a login with a tag that failed the check of its place. */
    val tagWarning: Boolean
        get() = this == TAG_LOGIN_OUT_OF_PLACE || this == TAG_LOGIN_LOCATION_UNKNOWN
}

/** The event this registry tells, or `null` when it is not the registry of an account or its payload is none of the [AccountEvent] payloads. */
val Registry.accountEvent: AccountEvent?
    get() = AccountEvent.entries.firstOrNull { it.payload == payload }.takeIf { entityType == EntityType.ACCOUNT }

/**
 * Gets the activity of a user over a range, newest first: the registry entries of the requests the user made, and those of the events of its account, also when another user caused them.
 *
 * @param userUuid The unique identifier of the user.
 * @param from The start of the range.
 * @param to The end of the range.
 * @return The registry entries of the activity with [Registry.requestUtc] in the range.
 */
fun List<RegistryEntry>.toActivity(userUuid: Uuid, from: Instant, to: Instant): List<RegistryEntry> =
    filter { [registry] -> registry.requestUtc in from..to && (registry.userUuid == userUuid || (registry.entityUuid == userUuid && registry.accountEvent != null)) }
        .sortedByDescending { it.registry.requestUtc }

/**
 * Gets the first registry of each device a user made a request from.
 *
 * @param userUuid The unique identifier of the user.
 * @return The [Registry.requestUuid] of the earliest registry of the user for each [Registry.deviceUuid].
 */
fun List<RegistryEntry>.toNewDeviceRequests(userUuid: Uuid): Set<Uuid> =
    asSequence().map { it.registry }
        .filter { it.userUuid == userUuid }
        .groupBy { it.deviceUuid }
        .mapNotNull { [_, registries] -> registries.minByOrNull { it.requestUtc }?.requestUuid }
        .toSet()
