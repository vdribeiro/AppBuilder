package com.app.builder.domain.usecase.notification

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.firstOrNull
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import org.jetbrains.exposed.v1.core.ResultRow
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.inList
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.core.or
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.deleteWhere
import org.jetbrains.exposed.v1.r2dbc.select
import org.jetbrains.exposed.v1.r2dbc.selectAll
import org.jetbrains.exposed.v1.r2dbc.upsert
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.kotlin.toEnumOrNull
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.NotificationPreferenceTable
import com.app.builder.data.database.table.NotificationTable
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.serializer.decode
import com.app.builder.data.signal.InstanceSignal
import com.app.builder.domain.EntityType
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.domain.notification.notificationShownByDefault
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.Permissions
import com.app.builder.domain.permission.scope
import com.app.builder.domain.push.PushPayload
import com.app.builder.domain.usecase.Outcome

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

        val recipients = database.safeTransaction {
            val users = UserAccountTable
                .select(UserAccountTable.userUuid, UserAccountTable.permissions, UserAccountTable.deletedAt)
                .where { UserAccountTable.deletedAt.isNull() or (UserAccountTable.userUuid eq entityUuid) }
                .toList()
                .filter {
                    when {
                        it[UserAccountTable.deletedAt] != null -> entityType == EntityType.ACCOUNT && it[UserAccountTable.userUuid] == ownerUuid
                        it[UserAccountTable.userUuid] == ownerUuid -> true
                        entityType == EntityType.ROLE -> true
                        entityType == EntityType.NOTIFICATION -> false
                        else -> {
                            val permissions = decode<Permissions>(value = it[UserAccountTable.permissions])
                            val scope = permissions?.scope(permissionType = entityType.permissionType, action = PermissionAction.READ)
                                ?: permissions?.scope(permissionType = entityType.permissionType, action = PermissionAction.USE)
                            when (scope) {
                                PermissionScope.ALL -> true
                                PermissionScope.MINE -> ownerUuid == null
                                null -> false
                            }
                        }
                    }
                }
                .map { it[UserAccountTable.userUuid] }
            val preferences = NotificationPreferenceTable
                .select(NotificationPreferenceTable.userUuid, NotificationPreferenceTable.shown)
                .where { (NotificationPreferenceTable.entityType eq entityType.name) and (NotificationPreferenceTable.userUuid inList users) }
                .toList()
                .associate { it[NotificationPreferenceTable.userUuid] to it[NotificationPreferenceTable.shown] }
            users.associateWith { preferences[it] ?: entityType.notificationShownByDefault }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get the readers of $entityType $entityUuid", throwable = it)
            return@withContext false
        }

        recipients.entries.map { [userUuid, shown] ->
            val notification = PushPayload.EntityNotification(
                userUuid = userUuid,
                title = title,
                description = description,
                entityType = entityType,
                entityUuid = entityUuid,
                silent = userUuid == author?.userUuid || (ownerUuid != null && userUuid != ownerUuid) || !shown,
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

    override suspend fun getPreferences(userUuid: Uuid): Outcome<List<NotificationPreference>> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            NotificationPreferenceTable
                .selectAll()
                .where { NotificationPreferenceTable.userUuid eq userUuid }
                .toList()
                .mapNotNull { it.toPreference() }
                .let { Outcome.Success(data = it) }
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to get the notification preferences of user $userUuid", throwable = it)
            Outcome.Error
        }
    }

    override suspend fun setPreference(userUuid: Uuid, preference: NotificationPreference): Outcome<NotificationPreference> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            val stored = NotificationPreferenceTable
                .selectAll()
                .where { (NotificationPreferenceTable.userUuid eq userUuid) and (NotificationPreferenceTable.entityType eq preference.entityType.name) }
                .firstOrNull()
                ?.toPreference()
            if (stored != null && stored.modifiedAt > preference.modifiedAt) return@safeTransaction Outcome.Success(data = stored)

            NotificationPreferenceTable.upsert {
                it[NotificationPreferenceTable.userUuid] = userUuid
                it[NotificationPreferenceTable.entityType] = preference.entityType.name
                it[NotificationPreferenceTable.shown] = preference.shown
                it[NotificationPreferenceTable.modifiedAt] = preference.modifiedAt
            }
            Outcome.Success(data = preference)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to save the notification preference of user $userUuid for ${preference.entityType}", throwable = it)
            Outcome.Error
        }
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

    /**
     * Maps a database row to a [NotificationPreference] domain model.
     *
     * @receiver A row from [NotificationPreferenceTable].
     * @return The mapped [NotificationPreference], or `null` if the stored entity type is unrecognized.
     */
    private fun ResultRow.toPreference(): NotificationPreference? = NotificationPreference(
        entityType = this[NotificationPreferenceTable.entityType].toEnumOrNull() ?: run {
            Telemetry.error(tag = TAG, message = "Invalid entity type: ${this[NotificationPreferenceTable.entityType]}")
            return null
        },
        shown = this[NotificationPreferenceTable.shown],
        modifiedAt = this[NotificationPreferenceTable.modifiedAt],
    )

    companion object {
        private const val TAG = "NotificationGateway"

        /** The signal channel announcing the user UUID of every newly saved notification. */
        private const val NOTIFICATION_CHANNEL = "notification"
    }
}
