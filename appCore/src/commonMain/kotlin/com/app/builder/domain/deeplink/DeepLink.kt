package com.app.builder.domain.deeplink

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.getAndUpdate
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.EntityType

/** Deep links. */
@Serializable
sealed interface DeepLink {

    @Serializable
    @SerialName(value = "entity")
    data class Entity(
        val entityUuid: Uuid?,
        val entityType: EntityType
    ): DeepLink

    /**
     * Logs in to the account of a user.
     *
     * @property userUuid The unique identifier of the user the account belongs to.
     * @property secret The secret of the tag of the account.
     * @property identifier The serial number of the tag that was tapped, or `null` when it is unknown.
     * @property latitude The latitude in degrees of the place the tag was tapped in, or `null` when it is unknown.
     * @property longitude The longitude in degrees of the place the tag was tapped in, or `null` when it is unknown.
     */
    @Serializable
    @SerialName(value = "login")
    data class Login(
        val userUuid: Uuid,
        val secret: String,
        val identifier: String? = null,
        val latitude: Double? = null,
        val longitude: Double? = null,
    ): DeepLink {
        /**
         * Returns a string representation of the deep link with the secret masked.
         *
         * @return A sanitized string excluding the raw secret value.
         */
        override fun toString(): String = "Login(userUuid=$userUuid, secret=********)"
    }

    companion object {
        private const val TAG = "DeepLink"

        /** Backing state for [deepLink]. */
        private val _deepLink: MutableStateFlow<DeepLink?> = MutableStateFlow(value = null)
        /** The deep link waiting to be consumed, or `null` when there is none. */
        val deepLink: StateFlow<DeepLink?> = _deepLink.asStateFlow()

        /**
         * Sets a [deepLink].
         *
         * @param deepLink to send.
         */
        fun send(deepLink: DeepLink) {
            _deepLink.value = deepLink
        }

        /**
         * Consume the [deepLink].
         *
         * @param deepLink The deep link that was handled.
         */
        fun consume(deepLink: DeepLink) {
            _deepLink.compareAndSet(expect = deepLink, update = null)
        }

        /** Discards the [deepLink]. */
        fun reset() {
            _deepLink.getAndUpdate { null }
            Telemetry.info(tag = TAG, message = "Discarded the deep link.")
        }
    }
}