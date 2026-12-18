package com.app.builder.ui.navigation.registry

import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.core.locale.now
import com.app.builder.ui.feature.registry.RegistryReportItem

/** Actions supported by the Registry Report Screen. */
sealed interface RegistryReportScreenAction {
    /**
     * Changes the user the report is for.
     *
     * @param userUuid The unique identifier of the new user.
     */
    data class ChangeUser(val userUuid: Uuid): RegistryReportScreenAction
    /**
     * Changes the start of the range.
     *
     * @param from The new start of the range.
     */
    data class ChangeFrom(val from: Instant): RegistryReportScreenAction
    /**
     * Changes the end of the range.
     *
     * @param to The new end of the range.
     */
    data class ChangeTo(val to: Instant): RegistryReportScreenAction
    /**
     * Opens a registry.
     *
     * @param registryUuid The unique identifier of the registry.
     */
    data class SelectRegistry(val registryUuid: String): RegistryReportScreenAction
}

/**
 * State of the Registry Report Screen.
 *
 * @property userUuid UUID of the user the report is for, or `null` until the current user is known.
 * @property userName Name of the user the report is for, or `null` when it is not known.
 * @property from Start of the range.
 * @property to End of the range.
 * @property logins Number of logins of the user in the range.
 * @property tagWarnings Number of logins of the user in the range with a tag that failed the check of its place.
 * @property lastActivity Time of the latest request the user made in the range, or `null` when it made none.
 * @property items Activity of the user in the range, newest first.
 */
data class RegistryReportScreenState(
    val userUuid: Uuid? = null,
    val userName: String? = null,
    val from: Instant = now() - 7.days,
    val to: Instant = now(),
    val logins: Int = 0,
    val tagWarnings: Int = 0,
    val lastActivity: Instant? = null,
    val items: ImmutableList<RegistryReportItem> = persistentListOf(),
)
