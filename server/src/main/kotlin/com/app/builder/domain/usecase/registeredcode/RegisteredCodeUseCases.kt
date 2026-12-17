package com.app.builder.domain.usecase.registeredcode

import kotlin.time.Instant
import kotlin.uuid.Uuid
import com.app.builder.core.config.ServerConfigs
import com.app.builder.domain.EntityType
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registeredcode.RegisteredCodeCheck
import com.app.builder.domain.usecase.Outcome

/** Defines the business workflows for registered codes. */
interface RegisteredCodeUseCases {

    /**
     * Gets a page of registered codes stored after the given timestamp, newest first.
     *
     * @param lastSyncUtc The fixed lower bound below which results are already synced.
     * @param cursorUtc The `receivedAt` of the last registered code consumed in the previous page, for descending cursor continuation.
     * @param cursorUuid The UUID of the last registered code consumed in the previous page, tie-breaking [cursorUtc].
     * @param pageSize The maximum number of entries to return, clamped to [ServerConfigs.maxPageSize].
     * @return [Outcome.Success] with the [RegisteredCode] objects, or [Outcome.Error] when the operation failed.
     */
    suspend fun getRegisteredCodes(
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<RegisteredCode>>

    /**
     * Gets a single registered code by UUID.
     *
     * @param uuid The registered code's unique identifier.
     * @return [Outcome.Success] with the [RegisteredCode], [Outcome.NotFound] when it does not exist, or [Outcome.Error] when the operation failed.
     */
    suspend fun getRegisteredCode(uuid: Uuid): Outcome<RegisteredCode>

    /**
     * Inserts a new registered code or updates an existing one.
     * A registered code that is not deleted replaces every other one of the same [RegisteredCode.type] and [RegisteredCode.identifier], which are deleted.
     *
     * @param registeredCode The [RegisteredCode] to be inserted or updated.
     * @return [Outcome.Success] with the unique identifiers of the registered codes it replaced, or [Outcome.Error] when the operation failed.
     */
    suspend fun upsertRegisteredCode(registeredCode: RegisteredCode): Outcome<List<Uuid>>

    /**
     * Checks a physical code against the registered codes of the instruction it carries, within [ServerConfigs.registeredCodeRadius] of the place a registered code stays in.
     *
     * @param type The kind of the code.
     * @param identifier What tells the code apart from every other code of its [type], or `null` when it is unknown.
     * @param instruction What the instruction of the code does.
     * @param entityType The type of entity the instruction acts on.
     * @param entityUuid The unique identifier of the entity the instruction acts on, or `null` when it acts on the type alone.
     * @param latitude The latitude in degrees of the place the code is in, or `null` when it is unknown.
     * @param longitude The longitude in degrees of the place the code is in, or `null` when it is unknown.
     * @return [Outcome.Success] with the [RegisteredCodeCheck], or [Outcome.Error] when the operation failed.
     */
    suspend fun checkRegisteredCode(
        type: RegisteredCode.Type,
        identifier: String?,
        instruction: RegisteredCode.Instruction,
        entityType: EntityType,
        entityUuid: Uuid?,
        latitude: Double?,
        longitude: Double?
    ): Outcome<RegisteredCodeCheck>
}
