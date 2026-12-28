package com.app.builder.domain.usecase.registeredcode

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.select
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.update
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.kotlin.toEnumOrNull
import com.app.builder.core.locale.now
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.RegisteredCodeTable
import com.app.builder.data.database.table.getPage
import com.app.builder.data.database.table.getRow
import com.app.builder.data.database.table.upsertStamped
import com.app.builder.domain.EntityType
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registeredcode.RegisteredCodeCheck
import com.app.builder.domain.registeredcode.check
import com.app.builder.domain.usecase.Outcome

/**
 * Gateway implementation for registered code use cases.
 *
 * @property database The database instance used to execute transactions.
 */
class RegisteredCodeGateway(
    private val database: R2dbcDatabase
): RegisteredCodeUseCases {

    override suspend fun getRegisteredCodes(
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<RegisteredCode>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            RegisteredCodeTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize)
                .mapNotNull { it.toRegisteredCode() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get registered codes since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun getRegisteredCode(uuid: Uuid): Outcome<RegisteredCode> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            RegisteredCodeTable
                .getRow(uuid = uuid)
                ?.toRegisteredCode()
                ?.let { Outcome.Success(data = it) }
                ?: Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get registered code $uuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertRegisteredCode(registeredCode: RegisteredCode): Outcome<List<Uuid>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            val replaced = when (registeredCode.deletedAt) {
                null -> RegisteredCodeTable
                    .select(RegisteredCodeTable.uuid)
                    .where {
                        (RegisteredCodeTable.type eq registeredCode.type.name) and
                                (RegisteredCodeTable.identifier eq registeredCode.identifier) and
                                (RegisteredCodeTable.uuid neq registeredCode.uuid) and
                                RegisteredCodeTable.deletedAt.isNull()
                    }
                    .map { it[RegisteredCodeTable.uuid] }
                    .toList()

                else -> emptyList()
            }
            val now = now()
            replaced.forEach { uuid ->
                RegisteredCodeTable.update(where = { RegisteredCodeTable.uuid eq uuid }) {
                    it[RegisteredCodeTable.modifiedAt] = now
                    it[RegisteredCodeTable.receivedAt] = now
                    it[RegisteredCodeTable.deletedAt] = now
                }
            }
            RegisteredCodeTable.upsertStamped(uuid = registeredCode.uuid, createdAt = registeredCode.createdAt, modifiedAt = registeredCode.modifiedAt, deletedAt = registeredCode.deletedAt) {
                it[RegisteredCodeTable.type] = registeredCode.type.name
                it[RegisteredCodeTable.identifier] = registeredCode.identifier
                it[RegisteredCodeTable.instruction] = registeredCode.instruction.name
                it[RegisteredCodeTable.entityType] = registeredCode.entityType.name
                it[RegisteredCodeTable.entityUuid] = registeredCode.entityUuid
                it[RegisteredCodeTable.latitude] = registeredCode.latitude
                it[RegisteredCodeTable.longitude] = registeredCode.longitude
            }
            Outcome.Success(data = replaced)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to upsert registered code ${registeredCode.uuid}", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun checkRegisteredCode(
        type: RegisteredCode.Type,
        identifier: String?,
        instruction: RegisteredCode.Instruction,
        entityType: EntityType,
        entityUuid: Uuid?,
        latitude: Double?,
        longitude: Double?
    ): Outcome<RegisteredCodeCheck> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            RegisteredCodeTable
                .selectAll()
                .where {
                    (RegisteredCodeTable.instruction eq instruction.name) and
                            (RegisteredCodeTable.entityType eq entityType.name) and
                            (if (entityUuid == null) RegisteredCodeTable.entityUuid.isNull() else RegisteredCodeTable.entityUuid eq entityUuid) and
                            RegisteredCodeTable.deletedAt.isNull()
                }
                .toList()
                .mapNotNull { it.toRegisteredCode() }
                .check(type = type, identifier = identifier, latitude = latitude, longitude = longitude, radius = ServerConfigs.value.registeredCodeRadius)
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to check a registered code", throwable = it)
            Outcome.Error
        }
    }

    /**
     * Maps a database row to a [RegisteredCode] domain model.
     *
     * @receiver A row from [RegisteredCodeTable].
     * @return The mapped [RegisteredCode], or `null` if a stored type or instruction is unrecognized.
     */
    private fun ResultRow.toRegisteredCode(): RegisteredCode? = RegisteredCode(
        uuid = this[RegisteredCodeTable.uuid],
        modifiedAt = this[RegisteredCodeTable.modifiedAt],
        createdAt = this[RegisteredCodeTable.createdAt],
        receivedAt = this[RegisteredCodeTable.receivedAt],
        deletedAt = this[RegisteredCodeTable.deletedAt],
        type = this[RegisteredCodeTable.type].toEnumOrNull() ?: return invalid(),
        identifier = this[RegisteredCodeTable.identifier],
        instruction = this[RegisteredCodeTable.instruction].toEnumOrNull() ?: return invalid(),
        entityType = this[RegisteredCodeTable.entityType].toEnumOrNull() ?: return invalid(),
        entityUuid = this[RegisteredCodeTable.entityUuid],
        latitude = this[RegisteredCodeTable.latitude],
        longitude = this[RegisteredCodeTable.longitude],
    )

    /**
     * Reports a row whose type, instruction or entity type is unrecognized.
     *
     * @receiver The row from [RegisteredCodeTable].
     * @return `null`, for the row is not mapped.
     */
    private fun ResultRow.invalid(): RegisteredCode? {
        Telemetry.error(tag = TAG, message = "Invalid registered code ${this[RegisteredCodeTable.uuid]}")
        return null
    }

    companion object {
        private const val TAG = "RegisteredCodeGateway"
    }
}
