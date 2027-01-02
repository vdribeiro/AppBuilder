package com.app.builder.domain.nfc

import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import com.app.builder.Dependency
import com.app.builder.Dependency.getUserGraph
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.devicelocation.getLastKnownLocation
import com.app.builder.core.locale.getLocalDateTime
import com.app.builder.core.nfc.NfcRecord
import com.app.builder.core.nfc.NfcTag
import com.app.builder.core.nfc.TagProvider
import com.app.builder.core.security.uuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.RequiredUpdate
import com.app.builder.domain.EntityType
import com.app.builder.domain.building.Building
import com.app.builder.domain.deeplink.DeepLink
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.gateway.Repositories
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.gateway.devicelocation.toDeviceLocation
import com.app.builder.domain.material.Material
import com.app.builder.domain.push.PushPayload
import com.app.builder.domain.push.show
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registeredcode.RegisteredCodeCheck
import com.app.builder.domain.task.Task
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.user.User
import com.app.builder.core.devicelocation.DeviceLocation as DeviceLocationFix

/**
 * Manager implementation for NFC tags processing.
 * Written entities always use the current or guest, if none is signed in, user's use cases, since a tag carries no user context of its own.
 *
 * @property appGraph dependency index.
 * @property tags The tag reads to process.
 * @property lastKnownLocation Returns the last known location of this device, or `null` when there is none.
 * @property showNotification Shows a notification to the user, with its title and description translated, returning whether it was shown.
 */
class TagManager(
    private val appGraph: Dependency.AppGraph,
    private val tags: Flow<NfcTag> = TagProvider.tags,
    private val lastKnownLocation: suspend () -> DeviceLocationFix? = ::getLastKnownLocation,
    private val showNotification: suspend (PushPayload) -> Boolean = PushPayload::show,
): TagService {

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
     * Listens for tags.
     * If the job is already running, this is a no-op.
     */
    private fun startJob() {
        if (job?.isActive != true) job = scope.launch(context = Dispatcher.IO) {
            tags.collect { handleTag(tag = it) }
        }
    }

    /**
     * Handle a tag read.
     *
     * @param tag The tag to process.
     */
    private suspend fun handleTag(tag: NfcTag) = withContext(context = Dispatcher.IO) {
        runSuspendCatching {
            if (RequiredUpdate.value != null) {
                Telemetry.info(tag = TAG, message = "Ignoring tag ${tag.id}, an update is required")
                showNotification(PushPayload.Notification(title = "update_required_title", description = "update_required_tag"))
                return@runSuspendCatching
            }

            tag.records.forEach { record ->
                when (record) {
                    is NfcRecord.Open -> {
                        check(tag = tag, instruction = RegisteredCode.Instruction.OPEN, entityType = record.entityType, entityUuid = record.entityUuid)
                        DeepLink.send(deepLink = record.toDeepLink())
                    }

                    is NfcRecord.Upsert -> {
                        val check = check(tag = tag, instruction = RegisteredCode.Instruction.CREATE, entityType = record.entityType, entityUuid = record.entityUuid)
                        upsert(record = record, check = check)
                    }

                    is NfcRecord.Login -> {
                        val location = if (ClientFlags.value.registeredCodes) lastKnownLocation() else null
                        DeepLink.send(deepLink = record.toDeepLink(identifier = tag.id.takeIf { ClientFlags.value.registeredCodes && it.isNotBlank() }, location = location))
                    }

                    is NfcRecord.Raw -> Unit
                }
            }
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to process tag ${tag.id}", throwable = it)
        }
    }

    /**
     * Checks [tag] against the registered codes of an instruction it carries, and shows a notification warning the user when the check fails.
     *
     * @param tag The tag that was tapped.
     * @param instruction What the instruction does.
     * @param entityType The type of entity the instruction acts on.
     * @param entityUuid The unique identifier of the entity the instruction acts on, or `null` when it acts on the type alone.
     * @return The result of the check, which is [RegisteredCodeCheck.PASSED] while [ClientFlags.registeredCodes] is off.
     */
    private suspend fun check(tag: NfcTag, instruction: RegisteredCode.Instruction, entityType: EntityType, entityUuid: Uuid?): RegisteredCodeCheck {
        if (!ClientFlags.value.registeredCodes) return RegisteredCodeCheck.PASSED
        val location = lastKnownLocation()
        val check = appGraph.getRepositories().registeredCodeRepository.checkCode(
            type = RegisteredCode.Type.NFC,
            identifier = tag.id.takeIf { it.isNotBlank() },
            instruction = instruction,
            entityType = entityType,
            entityUuid = entityUuid,
            latitude = location?.latitude,
            longitude = location?.longitude
        )
        val description = when (check) {
            RegisteredCodeCheck.PASSED -> return check
            RegisteredCodeCheck.UNREGISTERED -> "nfc_check_unregistered"
            RegisteredCodeCheck.OUT_OF_PLACE -> "nfc_check_out_of_place"
            RegisteredCodeCheck.LOCATION_UNKNOWN -> "nfc_check_location_unknown"
        }
        Telemetry.error(tag = TAG, message = "Tag ${tag.id} failed the registered code check: $check")
        showNotification(PushPayload.Notification(title = "nfc_check_title", description = description))
        return check
    }

    /**
     * Inserts a new entity or updates the existing one for [record].
     *
     * @param record The record to upsert.
     * @param check The result of checking the tag against the registered codes of [record], stored as the warning of a time punch when it failed.
     */
    private suspend fun upsert(record: NfcRecord.Upsert, check: RegisteredCodeCheck) {
        val useCases = appGraph.getUseCases()
        val dateTime = getLocalDateTime()
        val uuid = record.entityUuid ?: uuid()
        when (record.entityType) {
            EntityType.TIME_PUNCH -> useCases.authenticationUseCases.observeCurrentUser().first()?.let { user ->
                val deviceLocation = lastKnownLocation()?.toDeviceLocation(userUuid = user.uuid)
                val warning = when (check) {
                    RegisteredCodeCheck.PASSED -> null
                    RegisteredCodeCheck.UNREGISTERED -> TimePunch.Warning.UNREGISTERED
                    RegisteredCodeCheck.OUT_OF_PLACE -> TimePunch.Warning.OUT_OF_PLACE
                    RegisteredCodeCheck.LOCATION_UNKNOWN -> TimePunch.Warning.LOCATION_UNKNOWN
                }
                val timePunch = TimePunch(userUuid = user.uuid, source = TimePunch.Source.NFC, deviceLocationUuid = deviceLocation?.uuid, warning = warning)
                useCases.timePunchUseCases.upsertTimePunch(timePunch = timePunch)
                deviceLocation?.let { useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = it) }
                DeepLink.send(deepLink = DeepLink.Entity(entityUuid = timePunch.uuid, entityType = EntityType.TIME_PUNCH))
            }

            EntityType.DEVICE_LOCATION -> useCases.authenticationUseCases.observeCurrentUser().first()?.let { user ->
                lastKnownLocation()?.let { useCases.deviceLocationUseCases.upsertDeviceLocation(deviceLocation = it.toDeviceLocation(userUuid = user.uuid)) }
            }

            EntityType.USER -> useCases.userUseCases.upsertUser(user = User(uuid = uuid, name = dateTime))
            EntityType.TASK -> useCases.authenticationUseCases.observeCurrentUser().first()?.let { user ->
                useCases.taskUseCases.upsertTask(task = Task(uuid = uuid, title = dateTime, userUuid = user.uuid))
            }

            EntityType.BUILDING -> useCases.buildingUseCases.upsertBuilding(building = Building(uuid = uuid, name = dateTime))
            EntityType.EQUIPMENT -> useCases.equipmentUseCases.upsertEquipment(equipment = Equipment(uuid = uuid, name = dateTime))
            EntityType.MATERIAL -> useCases.materialUseCases.upsertMaterial(material = Material(uuid = uuid, name = dateTime))
            EntityType.FILE,
            EntityType.REGISTERED_CODE,
            EntityType.CLIENT_FLAG,
            EntityType.CLIENT_CONFIG,
            EntityType.SERVER_FLAG,
            EntityType.SERVER_CONFIG,
            EntityType.REGISTRY,
            EntityType.NOTIFICATION,
            EntityType.TRANSLATION,
            EntityType.ACCOUNT,
            EntityType.ROLE,
            EntityType.BUILDING_EQUIPMENT,
            EntityType.BUILDING_MATERIAL,
            EntityType.BUILDING_USER,
            EntityType.EQUIPMENT_USER -> Unit
        }
    }

    /**
     * Get the graph of the current user.
     *
     * @return The [Dependency.UserGraph] of the user that is signed in, or the guest one when none is.
     */
    private suspend fun Dependency.AppGraph.getCurrentUserGraph(): Dependency.UserGraph {
        val user = userGraph.useCases.authenticationUseCases.observeCurrentUser().first()
        return getUserGraph(userUuid = user?.uuid) ?: userGraph
    }

    /**
     * Get the use cases of the current user.
     *
     * @return A [UseCases] instance.
     */
    private suspend fun Dependency.AppGraph.getUseCases(): UseCases = getCurrentUserGraph().useCases

    /**
     * Get the repositories of the current user.
     *
     * @return A [Repositories] instance.
     */
    private suspend fun Dependency.AppGraph.getRepositories(): Repositories = getCurrentUserGraph().repositories

    /**
     * Maps a record that opens an entity to its [DeepLink.Entity].
     *
     * @return The corresponding [DeepLink.Entity] instance.
     */
    private fun NfcRecord.Open.toDeepLink(): DeepLink.Entity = DeepLink.Entity(entityUuid = entityUuid, entityType = entityType)

    /**
     * Maps a record that logs a user in to its [DeepLink.Login].
     *
     * @param identifier The identifier of the tag the record was read from, or `null` when it is not sent.
     * @param location Where the tag was read, or `null` when it is not sent.
     * @return The corresponding [DeepLink.Login] instance.
     */
    private fun NfcRecord.Login.toDeepLink(identifier: String?, location: DeviceLocationFix?): DeepLink.Login = DeepLink.Login(
        userUuid = userUuid,
        secret = secret,
        identifier = identifier,
        latitude = location?.latitude,
        longitude = location?.longitude
    )

    companion object {
        private const val TAG = "TagManager"
    }
}
