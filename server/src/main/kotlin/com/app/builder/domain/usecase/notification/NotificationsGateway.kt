package com.app.builder.domain.usecase.notification

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.select
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.upsert
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.NotificationTable
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.serializer.decode
import com.app.builder.data.signal.InstanceSignal
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.PushPayload
import com.app.builder.domain.grants
import com.app.builder.toEnumOrNull

/**
 * Gateway implementation for notifications use cases.
 *
 * @property database The database instance used to execute transactions.
 * @property instanceSignal Signals new notifications to observers on every server instance.
 */
class NotificationsGateway(
    private val database: R2dbcDatabase,
    private val instanceSignal: InstanceSignal
): NotificationsUseCases {

    /** Emits every notification saved through this instance. */
    private val savedNotifications = MutableSharedFlow<PushPayload>()

    override fun observeNotifications(userUuid: Uuid): Flow<List<PushPayload>> = flow {
        emit(value = getNotifications(userUuid))
        instanceSignal
            .observe(channel = NOTIFICATION_CHANNEL)
            .filter { targetUserUuid -> targetUserUuid == userUuid.toString() }
            .collect { emit(value = getNotifications(userUuid)) }
    }.flowOn(context = Dispatcher.IO)

    override fun observeSavedNotifications(): Flow<PushPayload> = savedNotifications.asSharedFlow()

    override suspend fun saveNotification(
        title: String,
        description: String,
        entityType: EntityType,
        entityUuid: Uuid,
        ownerUuid: Uuid?,
        author: Author?
    ): Boolean = withContext(context = Dispatcher.IO) {
        if (!ServerFlags.value.pushSocket && !ServerFlags.value.pushFirebase) return@withContext false

        val users = database.safeTransaction {
            UserAccountTable
                .select(UserAccountTable.userUuid, UserAccountTable.permissions, UserAccountTable.deletedAt)
                .where { UserAccountTable.deletedAt.isNull() or (UserAccountTable.userUuid eq entityUuid) }
                .toList()
                .filter {
                    when {
                        it[UserAccountTable.deletedAt] != null -> entityType == EntityType.ACCOUNT && it[UserAccountTable.userUuid] == ownerUuid
                        else -> it[UserAccountTable.userUuid] == ownerUuid || decode<Map<PermissionType, Permission>>(value = it[UserAccountTable.permissions])?.grants(permissionType = entityType.permissionType, permission = Permission.READ) == true
                    }
                }
                .map { it[UserAccountTable.userUuid] }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get the readers of $entityType $entityUuid", throwable = it)
            return@withContext false
        }

        users.map { userUuid ->
            val notification = PushPayload.EntityNotification(
                userUuid = userUuid,
                title = title,
                description = description,
                entityType = entityType,
                entityUuid = entityUuid,
                silent = userUuid != ownerUuid || author?.userUuid == ownerUuid,
                authorDeviceUuid = author?.deviceUuid?.takeIf { userUuid == author.userUuid }
            )
            database.safeTransaction {
                NotificationTable.upsert {
                    it[NotificationTable.uuid] = notification.uuid
                    it[NotificationTable.userUuid] = notification.userUuid
                    it[NotificationTable.title] = notification.title
                    it[NotificationTable.description] = notification.description
                    it[NotificationTable.entityType] = notification.entityType.name
                    it[NotificationTable.entityUuid] = notification.entityUuid
                    it[NotificationTable.silent] = notification.silent
                    it[NotificationTable.authorDeviceUuid] = notification.authorDeviceUuid
                }.insertedCount > 0
            }.onFailure {
                Telemetry.error(tag = TAG, message = "Failed to save notification", throwable = it)
            }.getOrDefault(defaultValue = false).also {
                if (it) {
                    savedNotifications.emit(value = notification)
                    instanceSignal.notify(channel = NOTIFICATION_CHANNEL, payload = notification.userUuid.toString())
                }
            }
        }.all { it }
    }

    override suspend fun deleteNotification(notificationUuid: Uuid): Boolean = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            NotificationTable.deleteWhere { NotificationTable.uuid eq notificationUuid } > 0
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to delete pending notifications $notificationUuid", throwable = it)
        }.getOrDefault(defaultValue = false)
    }

    /**
     * Retrieves pending notifications for a user.
     *
     * @param userUuid The UUID of the user.
     * @return A list of pending notifications.
     */
    private suspend fun getNotifications(userUuid: Uuid): List<PushPayload> = database.safeTransaction {
        NotificationTable
            .selectAll()
            .where { NotificationTable.userUuid eq userUuid }
            .toList()
            .mapNotNull { it.toNotification() }
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to get pending notifications for user $userUuid", throwable = it)
    }.getOrDefault(defaultValue = emptyList())

    /**
     * Maps a database row to a [PushPayload.EntityNotification] domain model.
     *
     * @receiver A row from [NotificationTable].
     * @return The mapped [PushPayload.EntityNotification], or `null` if the stored entity type is unrecognized.
     */
    private fun ResultRow.toNotification(): PushPayload.EntityNotification? = PushPayload.EntityNotification(
        uuid = this[NotificationTable.uuid],
        userUuid = this[NotificationTable.userUuid],
        title = this[NotificationTable.title],
        description = this[NotificationTable.description],
        entityType = this[NotificationTable.entityType].toEnumOrNull() ?: run {
            Telemetry.error(tag = TAG, message = "Invalid entity type: ${this[NotificationTable.entityType]}")
            return null
        },
        entityUuid = this[NotificationTable.entityUuid],
        silent = this[NotificationTable.silent],
        authorDeviceUuid = this[NotificationTable.authorDeviceUuid],
    )

    companion object {
        private const val TAG = "NotificationGateway"

        /** The signal channel announcing the user UUID of every newly saved notification. */
        private const val NOTIFICATION_CHANNEL = "notification"
    }
}
