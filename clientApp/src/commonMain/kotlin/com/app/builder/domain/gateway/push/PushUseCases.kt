package com.app.builder.domain.gateway.push

import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.EntityType
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.domain.push.PushPayload

/** Defines the business workflows for sending push payloads and for the notification preferences of the current user. */
interface PushUseCases {

    /**
     * Sends a [PushPayload].
     *
     * @param pushPayload The push payload to send.
     * @return `true` if the push was sent successfully, `false` otherwise.
     */
    suspend fun push(pushPayload: PushPayload): Boolean

    /**
     * Observes the notification preferences of the current user.
     *
     * @return [Flow] emitting the [NotificationPreference]s the current user saved.
     */
    fun observeNotificationPreferences(): Flow<List<NotificationPreference>>

    /**
     * Saves whether the notifications of an entity type are shown to the current user.
     *
     * @param entityType The entity type.
     * @param shown Whether its notifications are shown.
     */
    suspend fun setNotificationPreference(entityType: EntityType, shown: Boolean)
}
