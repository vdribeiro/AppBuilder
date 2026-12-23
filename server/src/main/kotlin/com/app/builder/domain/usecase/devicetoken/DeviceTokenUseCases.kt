package com.app.builder.domain.usecase.devicetoken

import kotlin.uuid.Uuid
import com.app.builder.domain.devicetoken.DeviceToken
import com.app.builder.domain.usecase.Outcome

/** Defines the business workflows for managing device push tokens. */
interface DeviceTokenUseCases {

    /**
     * Registers or updates a device's Firebase installation ID for a user.
     *
     * @param userUuid The owning user's UUID.
     * @param registration The device token registration form.
     * @return [Outcome.Success] when persisted, or [Outcome.Error] when the operation failed.
     */
    suspend fun registerToken(userUuid: Uuid, registration: DeviceToken): Outcome<Unit>

    /**
     * Retrieves all registered device tokens for a user.
     *
     * @param userUuid The target user's UUID.
     * @return [Outcome.Success] with the registered [DeviceToken]s of the user, or [Outcome.Error] when the operation failed.
     */
    suspend fun getTokens(userUuid: Uuid): Outcome<List<DeviceToken>>

    /**
     * Removes a device token.
     *
     * @param token The Firebase installation ID to remove.
     * @return [Outcome.Success] when a token was removed, [Outcome.NotFound] when none matched, or [Outcome.Error] when the operation failed.
     */
    suspend fun removeToken(token: String): Outcome<Unit>

    /**
     * Removes the registration of a user's device.
     *
     * @param userUuid The owning user's UUID.
     * @param deviceUuid The device's UUID.
     * @return [Outcome.Success] when a registration was removed, [Outcome.NotFound] when none matched, or [Outcome.Error] when the operation failed.
     */
    suspend fun removeDeviceToken(userUuid: Uuid, deviceUuid: Uuid): Outcome<Unit>
}
