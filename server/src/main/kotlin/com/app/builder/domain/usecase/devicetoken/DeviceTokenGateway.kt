package com.app.builder.domain.usecase.devicetoken

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.neq
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.upsert
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.platform.OS
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.DeviceTokenTable
import com.app.builder.domain.devicetoken.DeviceToken
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.toOutcome

/**
 * Gateway implementation for device token use cases.
 *
 * @property database The database instance used to execute transactions.
 */
class DeviceTokenGateway(
    private val database: R2dbcDatabase
): DeviceTokenUseCases {

    override suspend fun registerToken(userUuid: Uuid, registration: DeviceToken): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            DeviceTokenTable.deleteWhere {
                (DeviceTokenTable.token eq registration.token) and (DeviceTokenTable.userUuid neq userUuid)
            }
            DeviceTokenTable.upsert {
                it[DeviceTokenTable.deviceUuid] = registration.deviceUuid!!
                it[DeviceTokenTable.userUuid] = userUuid
                it[DeviceTokenTable.token] = registration.token
                it[DeviceTokenTable.os] = registration.os.toString()
            }.insertedCount > 0
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to register device token for user $userUuid", throwable = it)
        }.getOrDefault(defaultValue = false).toOutcome()
    }

    override suspend fun getTokens(userUuid: Uuid): Outcome<List<DeviceToken>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            DeviceTokenTable
                .selectAll()
                .where { DeviceTokenTable.userUuid eq userUuid }
                .toList()
                .map {
                    DeviceToken(
                        deviceUuid = it[DeviceTokenTable.deviceUuid],
                        token = it[DeviceTokenTable.token],
                        os = OS.fromString(value = it[DeviceTokenTable.os])
                    )
                }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get device tokens for user $userUuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun removeToken(token: String): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            if (DeviceTokenTable.deleteWhere { DeviceTokenTable.token eq token } > 0) Outcome.Success(data = Unit) else Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to remove device token", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun removeDeviceToken(userUuid: Uuid, deviceUuid: Uuid): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            val removed = DeviceTokenTable.deleteWhere { (DeviceTokenTable.userUuid eq userUuid) and (DeviceTokenTable.deviceUuid eq deviceUuid) }
            if (removed > 0) Outcome.Success(data = Unit) else Outcome.NotFound
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to remove the device token of device $deviceUuid for user $userUuid", throwable = it)
            Outcome.Error
        }
    }

    companion object {
        private const val TAG = "DeviceTokenGateway"
    }
}
