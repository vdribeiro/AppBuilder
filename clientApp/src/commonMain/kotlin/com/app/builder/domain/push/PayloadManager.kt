package com.app.builder.domain.push

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import androidx.annotation.VisibleForTesting
import com.app.builder.Application
import com.app.builder.Application.sync
import com.app.builder.Dependency
import com.app.builder.Dependency.getUserGraph
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.device.getDeviceUuid
import com.app.builder.data.translation.TranslationCache
import com.app.builder.domain.EntityType
import com.app.builder.domain.gateway.Repositories

/**
 * Manager implementation for push payloads collections.
 *
 * @property appGraph dependency index.
 */
class PayloadManager(
    private val appGraph: Dependency.AppGraph
): PayloadService {

    /** An isolated scope for the manager's coroutine operations. */
    private val scope = CoroutineScope(context = SupervisorJob())

    /** Guards concurrent start()/stop() transitions. */
    private val mutex = Mutex()

    /** Tracks the currently active loop. */
    private var job: Job? = null

    override suspend fun stop() = withContext(context = Dispatcher.IO) {
        mutex.withLock {
            job?.cancelAndJoin()
            job = null
        }
    }

    override fun start() {
        if (!mutex.tryLock()) return
        try {
            startJob()
        } finally {
            mutex.unlock()
        }
    }

    /**
     * Listens for payloads.
     * If the job is already running, this is a no-op.
     */
    private fun startJob() {
        if (job?.isActive != true) job = scope.launch(context = Dispatcher.IO) {
            PushProvider.pushPayloads.collect { handlePushPayload(it) }
        }
    }

    /**
     * Handle push payloads.
     *
     * @param payload The push payload to process.
     */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal suspend fun handlePushPayload(payload: PushPayload) = withContext(context = Dispatcher.IO) {
        runSuspendCatching {
            when (payload) {
                is PushPayload.Notification -> payload.show()
                is PushPayload.EntityNotification -> if (payload.authorDeviceUuid != getDeviceUuid()) {
                    if (!payload.silent) payload.show()
                    sync(payload = payload)
                }

                is PushPayload.Translations -> sync(payload = payload)
                is PushPayload.Configs -> sync(payload = payload)
                is PushPayload.Sync -> sync(payload = payload)
                is PushPayload.Reset -> Application.reset()
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to process payload ${payload.uuid}", throwable = it)
        }
    }

    /**
     * Launches a data resync for the given entity.
     *
     * @param payload The push payload to process.
     */
    private suspend fun sync(payload: PushPayload.EntityNotification) {
        if (!ClientFlags.value.pushSync) return
        val entityUuid = payload.entityUuid ?: return
        when (payload.entityType) {
            EntityType.USER -> appGraph.getRepositories(payload = payload).userRepository.syncUser(uuid = entityUuid)
            EntityType.ACCOUNT -> appGraph.getRepositories(payload = payload).accountRepository.syncAccount(userUuid = entityUuid)
            EntityType.ROLE -> appGraph.getRepositories(payload = payload).roleRepository.syncRole(uuid = entityUuid)
            EntityType.TASK -> appGraph.getRepositories(payload = payload).taskRepository.syncTask(uuid = entityUuid)
            EntityType.FILE -> appGraph.getRepositories(payload = payload).fileRepository.syncFile(uuid = entityUuid)
            EntityType.TIME_PUNCH -> appGraph.getRepositories(payload = payload).timePunchRepository.syncTimePunch(uuid = entityUuid)
            EntityType.DEVICE_LOCATION -> appGraph.getRepositories(payload = payload).deviceLocationRepository.syncDeviceLocation(uuid = entityUuid)
            EntityType.REGISTERED_CODE -> appGraph.getRepositories(payload = payload).registeredCodeRepository.syncRegisteredCode(uuid = entityUuid)
            EntityType.EQUIPMENT -> appGraph.getRepositories(payload = payload).equipmentRepository.syncEquipment(uuid = entityUuid)
            EntityType.BUILDING -> appGraph.getRepositories(payload = payload).buildingRepository.syncBuilding(uuid = entityUuid)
            EntityType.BUILDING_EQUIPMENT -> appGraph.getRepositories(payload = payload).buildingEquipmentRepository.syncBuildingEquipment(uuid = entityUuid)
            EntityType.MATERIAL -> appGraph.getRepositories(payload = payload).materialRepository.syncMaterial(uuid = entityUuid)
            EntityType.BUILDING_MATERIAL -> appGraph.getRepositories(payload = payload).buildingMaterialRepository.syncBuildingMaterial(uuid = entityUuid)
            EntityType.BUILDING_USER -> appGraph.getRepositories(payload = payload).buildingUserRepository.syncBuildingUser(uuid = entityUuid)
            EntityType.EQUIPMENT_USER -> appGraph.getRepositories(payload = payload).equipmentUserRepository.syncEquipmentUser(uuid = entityUuid)
            EntityType.NOTIFICATION -> if (ClientFlags.value.notifications) appGraph.getRepositories(payload = payload).pushRepository.syncNotificationPreferences()
            EntityType.CLIENT_FLAG,
            EntityType.CLIENT_CONFIG,
            EntityType.SERVER_FLAG,
            EntityType.SERVER_CONFIG,
            EntityType.REGISTRY,
            EntityType.TRANSLATION -> Unit
        }
    }

    /**
     * Requests the sync of the translations.
     *
     * @param payload The push payload to process.
     */
    private suspend fun sync(payload: PushPayload.Translations) {
        val repositories = appGraph.getRepositories(payload = payload)
        repositories.translationRepository.syncTranslations()
    }

    /**
     * Requests the sync of the client feature flags and configs.
     *
     * @param payload The push payload to process.
     */
    private suspend fun sync(payload: PushPayload.Configs) {
        val repositories = appGraph.getRepositories(payload = payload)
        repositories.configRepository.syncFeatureFlags()
        repositories.configRepository.syncConfigs()
    }

    /**
     * Requests a total sync.
     *
     * @param payload The push payload to process.
     */
    private suspend fun sync(payload: PushPayload.Sync) {
        val repositories = appGraph.getRepositories(payload = payload)
        repositories.configRepository.syncFeatureFlags()
        repositories.configRepository.syncConfigs()
        repositories.translationRepository.syncTranslations()
        val userGraph = if (payload.userUuid == null) Application.userDependency.value else appGraph.getUserGraph(userUuid = payload.userUuid)
        if (userGraph != null && userGraph !== appGraph.userGraph) userGraph.sync()
    }

    /**
     * Get the repositories of a user, or the guest if the provided user is not recognized.
     *
     * @param payload The push payload to use.
     * @return A [Repositories] instance.
     */
    private suspend fun Dependency.AppGraph.getRepositories(payload: PushPayload): Repositories =
        (getUserGraph(userUuid = payload.userUuid) ?: userGraph).repositories

    companion object {
        private const val TAG = "PayloadManager"
    }
}

/**
 * Shows a notification with its title and description translated.
 *
 * @receiver The payload to show.
 * @return `true` if the notification was shown, `false` if it was not or the payload is not a notification.
 */
internal suspend fun PushPayload.show(): Boolean = withContext(context = Dispatcher.Default) {
    when (this@show) {
        is PushPayload.Notification -> NotificationProvider.showNotification(notification = copy(title = TranslationCache.get(key = title), description = TranslationCache.get(key = description)))
        is PushPayload.EntityNotification -> NotificationProvider.showNotification(notification = copy(title = TranslationCache.get(key = title), description = TranslationCache.get(key = description)))
        is PushPayload.Translations,
        is PushPayload.Configs,
        is PushPayload.Sync,
        is PushPayload.Reset -> false
    }
}
