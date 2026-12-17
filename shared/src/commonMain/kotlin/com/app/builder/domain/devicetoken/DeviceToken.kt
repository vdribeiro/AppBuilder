package com.app.builder.domain.devicetoken

import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.platform.OS

/**
 * FCM token.
 *
 * @property deviceUuid The unique identifier of the device.
 * @property token The FCM registration token for this device.
 * @property os The operating system of the device.
 */
@Serializable
data class DeviceToken(
    val deviceUuid: Uuid? = null,
    val token: String,
    val os: OS = OS.Unknown,
)