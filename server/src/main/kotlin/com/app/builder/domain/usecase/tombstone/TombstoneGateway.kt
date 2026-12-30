package com.app.builder.domain.usecase.tombstone

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.update
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.locale.now
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.BuildingEquipmentTable
import com.app.builder.data.database.table.BuildingMaterialTable
import com.app.builder.data.database.table.BuildingTable
import com.app.builder.data.database.table.BuildingUserTable
import com.app.builder.data.database.table.ConnectionTable
import com.app.builder.data.database.table.DeviceLocationTable
import com.app.builder.data.database.table.DeviceTokenTable
import com.app.builder.data.database.table.EquipmentTable
import com.app.builder.data.database.table.EquipmentUserTable
import com.app.builder.data.database.table.FileTable
import com.app.builder.data.database.table.MaterialTable
import com.app.builder.data.database.table.NotificationPreferenceTable
import com.app.builder.data.database.table.NotificationTable
import com.app.builder.data.database.table.RegisteredCodeTable
import com.app.builder.data.database.table.RoleTable
import com.app.builder.data.database.table.TaskTable
import com.app.builder.data.database.table.TicketTable
import com.app.builder.data.database.table.TimePunchTable
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.database.table.UserSessionTable
import com.app.builder.data.database.table.UserTable
import com.app.builder.data.database.table.getPurgeableUuids
import com.app.builder.data.database.table.isPurgeable
import com.app.builder.data.database.table.purge
import com.app.builder.domain.file.FileStorage
import com.app.builder.domain.usecase.Outcome

/**
 * Gateway implementation for tombstone use cases.
 *
 * @property database The database instance used to execute transactions.
 * @property fileStorage The storage holding the content of files.
 */
class TombstoneGateway(
    private val database: R2dbcDatabase,
    private val fileStorage: FileStorage
): TombstoneUseCases {

    override suspend fun purgeTombstones(before: Instant): Outcome<Int> = withContext(context = Dispatcher.IO) {
        val fileUuids = deleteFileContents(before = before).getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get the deleted files", throwable = it)
            return@withContext Outcome.Error
        }

        database.safeTransaction {
            val userUuids = UserTable.getPurgeableUuids(before = before)
            if (userUuids.isNotEmpty()) {
                UserAccountTable.deleteWhere { UserAccountTable.userUuid inList userUuids }
                UserSessionTable.deleteWhere { UserSessionTable.userUuid inList userUuids }
                DeviceTokenTable.deleteWhere { DeviceTokenTable.userUuid inList userUuids }
                ConnectionTable.deleteWhere { ConnectionTable.userUuid inList userUuids }
                TicketTable.deleteWhere { TicketTable.userUuid inList userUuids }
                NotificationTable.deleteWhere { NotificationTable.userUuid inList userUuids }
                NotificationPreferenceTable.deleteWhere { NotificationPreferenceTable.userUuid inList userUuids }
            }

            val purged = listOf(
                UserTable.purge(before = before),
                RoleTable.purge(before = before),
                TaskTable.purge(before = before),
                TimePunchTable.purge(before = before),
                DeviceLocationTable.purge(before = before),
                RegisteredCodeTable.purge(before = before),
                BuildingTable.purge(before = before),
                EquipmentTable.purge(before = before),
                MaterialTable.purge(before = before),
                BuildingEquipmentTable.purge(before = before),
                BuildingMaterialTable.purge(before = before),
                BuildingUserTable.purge(before = before),
                EquipmentUserTable.purge(before = before),
                FileTable.deleteWhere { FileTable.isPurgeable(before = before) and (FileTable.uuid inList fileUuids) }
            ).sum()
            Outcome.Success(data = purged)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to purge tombstones", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun purgePeriodically() = withContext(context = Dispatcher.IO) {
        while (isActive) {
            val outcome = purgeTombstones(before = now() - ServerConfigs.value.tombstoneRetention.milliseconds)
            if (outcome is Outcome.Success) Telemetry.info(tag = TAG, message = "Purged ${outcome.data} tombstones")
            delay(timeMillis = ServerConfigs.value.tombstonePurgeInterval)
        }
    }

    /**
     * Deletes the content of the deleted files whose `receivedAt` is before [before], and removes their size.
     *
     * @param before The `receivedAt` before which deleted files are purged.
     * @return The UUIDs of the files left without content, or the failure of getting the files.
     */
    private suspend fun deleteFileContents(before: Instant): Result<List<Uuid>> = database.safeTransaction {
        FileTable.update(where = { FileTable.isPurgeable(before = before) }) { it[FileTable.size] = null }
        FileTable.getPurgeableUuids(before = before)
    }.map { uuids ->
        uuids.filter { uuid ->
            runSuspendCatching { fileStorage.delete(uuid = uuid) }
                .onFailure { Telemetry.error(tag = TAG, message = "Unable to delete the content of file $uuid", throwable = it) }
                .getOrDefault(defaultValue = false)
        }
    }

    companion object {
        private const val TAG = "TombstoneGateway"
    }
}
