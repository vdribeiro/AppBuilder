package com.app.builder.domain.usecase.equipment

import kotlin.time.Instant
import kotlin.uuid.Uuid
import com.app.builder.core.config.ServerConfigs
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.usecase.Outcome

/** Defines the business workflows for managing equipments. */
interface EquipmentUseCases {

    /**
     * Gets a page of equipments updated after the given timestamp, newest first.
     *
     * @param userUuid When set, only the equipments linked to this user are returned. `null` returns every equipment.
     * @param lastSyncUtc The fixed lower bound below which results are already synced.
     * @param cursorUtc The `receivedAt` of the last equipment consumed in the previous page, for descending cursor continuation.
     * @param cursorUuid The UUID of the last equipment consumed in the previous page, tie-breaking [cursorUtc].
     * @param pageSize The maximum number of entries to return, clamped to [ServerConfigs.maxPageSize].
     * @return [Outcome.Success] with the [Equipment] objects, or [Outcome.Error] when the operation failed.
     */
    suspend fun getEquipments(
        userUuid: Uuid? = null,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Equipment>>

    /**
     * Gets a single equipment by UUID.
     *
     * @param uuid The equipment's unique identifier.
     * @return [Outcome.Success] with the [Equipment], [Outcome.NotFound] when it does not exist, or [Outcome.Error] when the operation failed.
     */
    suspend fun getEquipment(uuid: Uuid): Outcome<Equipment>

    /**
     * Checks if an equipment is linked to a user by a link that is not deleted.
     *
     * @param uuid The equipment's unique identifier.
     * @param userUuid The user's unique identifier.
     * @return [Outcome.Success] with whether they are linked, or [Outcome.Error] when the operation failed.
     */
    suspend fun isEquipmentOfUser(uuid: Uuid, userUuid: Uuid): Outcome<Boolean>

    /**
     * Inserts a new equipment or updates an existing one.
     *
     * @param equipment The [Equipment] to be inserted or updated.
     * @param linkedUserUuid The user to link the equipment to in the same transaction, or `null` to link none.
     * @return [Outcome.Success] when persisted, or [Outcome.Error] when the operation failed.
     */
    suspend fun upsertEquipment(equipment: Equipment, linkedUserUuid: Uuid? = null): Outcome<Unit>
}
