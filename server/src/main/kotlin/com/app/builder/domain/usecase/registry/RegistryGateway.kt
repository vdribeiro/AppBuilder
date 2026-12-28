package com.app.builder.domain.usecase.registry

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.upsert
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.kotlin.toEnumOrNull
import com.app.builder.core.locale.now
import com.app.builder.core.platform.OS
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.RegistryTable
import com.app.builder.data.database.table.getPage
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for the request registry use cases.
 *
 * @property database The database instance used to execute transactions.
 */
class RegistryGateway(
    private val database: R2dbcDatabase
): RegistryUseCases {

    override suspend fun getRegistries(
        userUuid: Uuid?,
        lastSyncUtc: Instant,
        cursorUtc: Instant?,
        cursorUuid: Uuid?,
        pageSize: Int
    ): Outcome<List<Registry>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            RegistryTable
                .getPage(lastSyncUtc = lastSyncUtc, cursorUtc = cursorUtc, cursorUuid = cursorUuid, pageSize = pageSize, where = userUuid?.let { RegistryTable.userUuid eq it })
                .map { it.toRegistry() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get registries since $lastSyncUtc", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun upsertRegistry(registry: Registry): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            RegistryTable.upsert {
                it[requestUuid] = registry.requestUuid
                it[requestType] = registry.requestType
                it[requestUtc] = registry.requestUtc
                it[requestSentUtc] = registry.requestSentUtc
                it[receivedAt] = now()
                it[userUuid] = registry.userUuid
                it[appVersion] = registry.appVersion
                it[os] = registry.os.toString()
                it[osVersion] = registry.osVersion
                it[brand] = registry.brand
                it[model] = registry.model
                it[deviceUuid] = registry.deviceUuid
                it[entityUuid] = registry.entityUuid
                it[entityType] = registry.entityType?.name
                it[payload] = registry.payload
                it[change] = registry.change?.name
            }.insertedCount > 0
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to save registry ${registry.requestUuid}", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()
    }

    /**
     * Maps a database row to a [Registry] domain model.
     *
     * @receiver A row from [RegistryTable].
     * @return The mapped [Registry].
     */
    private fun ResultRow.toRegistry(): Registry = Registry(
        requestUuid = this[RegistryTable.requestUuid],
        requestType = this[RegistryTable.requestType],
        requestUtc = this[RegistryTable.requestUtc],
        requestSentUtc = this[RegistryTable.requestSentUtc],
        receivedAt = this[RegistryTable.receivedAt],
        userUuid = this[RegistryTable.userUuid],
        appVersion = this[RegistryTable.appVersion],
        os = OS.fromString(value = this[RegistryTable.os]),
        osVersion = this[RegistryTable.osVersion],
        brand = this[RegistryTable.brand],
        model = this[RegistryTable.model],
        deviceUuid = this[RegistryTable.deviceUuid],
        entityUuid = this[RegistryTable.entityUuid],
        entityType = this[RegistryTable.entityType]?.toEnumOrNull(),
        payload = this[RegistryTable.payload],
        change = this[RegistryTable.change]?.toEnumOrNull(),
    )

    companion object {
        private const val TAG = "RegistryGateway"
    }
}
