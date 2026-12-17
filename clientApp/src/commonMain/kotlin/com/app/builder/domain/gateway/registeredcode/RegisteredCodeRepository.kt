package com.app.builder.domain.gateway.registeredcode

import kotlin.uuid.Uuid
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.domain.EntityType
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registeredcode.RegisteredCodeCheck
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult

/** Defines the repository for registered codes. */
interface RegisteredCodeRepository {

    /** Enqueues registered codes synchronization. */
    suspend fun syncRegisteredCodes()

    /**
     * Enqueues a registered code synchronization.
     *
     * @param uuid The unique identifier of the registered code to sync.
     */
    suspend fun syncRegisteredCode(uuid: Uuid)

    /**
     * Attempts to fetch the latest registered codes from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncRegisteredCodes(job: Job): JobResult

    /**
     * Attempts to fetch a registered code from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncRegisteredCode(job: Job): JobResult

    /**
     * Executes the background job to upsert a registered code, handling synchronization with the remote server.
     *
     * @param job The persistent background [Job] responsible for the upsert execution.
     * @return The [JobResult].
     */
    suspend fun executeUpsertRegisteredCode(job: Job): JobResult

    /**
     * Checks a physical code against the registered codes of the instruction it carries that are stored on this device, within [ServerConfigs.registeredCodeRadius] of the place a registered code stays in.
     *
     * @param type The kind of the code.
     * @param identifier What tells the code apart from every other code of its [type], or `null` when it is unknown.
     * @param instruction What the instruction of the code does.
     * @param entityType The type of entity the instruction acts on.
     * @param entityUuid The unique identifier of the entity the instruction acts on, or `null` when it acts on the type alone.
     * @param latitude The latitude in degrees of the place the code is in, or `null` when it is unknown.
     * @param longitude The longitude in degrees of the place the code is in, or `null` when it is unknown.
     * @return The result of the check, which is [RegisteredCodeCheck.PASSED] while [ClientFlags.registeredCodes] is off.
     */
    suspend fun checkCode(
        type: RegisteredCode.Type,
        identifier: String?,
        instruction: RegisteredCode.Instruction,
        entityType: EntityType,
        entityUuid: Uuid?,
        latitude: Double?,
        longitude: Double?
    ): RegisteredCodeCheck
}
