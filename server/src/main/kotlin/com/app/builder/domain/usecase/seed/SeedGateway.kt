package com.app.builder.domain.usecase.seed

import kotlin.time.Duration.Companion.days
import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.withContext
import androidx.annotation.VisibleForTesting
import org.jetbrains.exposed.v1.core.Column
import org.jetbrains.exposed.v1.core.Table
import org.jetbrains.exposed.v1.core.statements.BatchInsertStatement
import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import org.jetbrains.exposed.v1.r2dbc.batchInsert
import org.jetbrains.exposed.v1.r2dbc.select
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.locale.now
import com.app.builder.core.platform.Env
import com.app.builder.core.platform.readResource
import com.app.builder.core.security.hashPassword
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.BuildingEquipmentTable
import com.app.builder.data.database.table.BuildingMaterialTable
import com.app.builder.data.database.table.BuildingTable
import com.app.builder.data.database.table.BuildingUserTable
import com.app.builder.data.database.table.DeviceLocationTable
import com.app.builder.data.database.table.EquipmentTable
import com.app.builder.data.database.table.EquipmentUserTable
import com.app.builder.data.database.table.FileTable
import com.app.builder.data.database.table.MaterialTable
import com.app.builder.data.database.table.NotificationPreferenceTable
import com.app.builder.data.database.table.RegisteredCodeTable
import com.app.builder.data.database.table.RegistryTable
import com.app.builder.data.database.table.RoleTable
import com.app.builder.data.database.table.TaskTable
import com.app.builder.data.database.table.TimePunchTable
import com.app.builder.data.database.table.TranslationTable
import com.app.builder.data.database.table.UserAccountTable
import com.app.builder.data.database.table.UserTable
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.account.Account
import com.app.builder.domain.authentication.RegistrationForm
import com.app.builder.domain.building.Building
import com.app.builder.domain.buildingequipment.BuildingEquipment
import com.app.builder.domain.buildingmaterial.BuildingMaterial
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.material.Material
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.domain.permission.fullPermissions
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.role.Role
import com.app.builder.domain.task.Task
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.translation.Translation
import com.app.builder.domain.translation.decodeTranslations
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.account.AccountUseCases
import com.app.builder.domain.usecase.authentication.AuthenticationUseCases
import com.app.builder.domain.usecase.authentication.RegisterOutcome
import com.app.builder.domain.usecase.seed.SeedGateway.Companion.ROLES_RESOURCE
import com.app.builder.domain.usecase.seed.SeedGateway.Companion.SEED_RESOURCE
import com.app.builder.domain.usecase.seed.SeedGateway.Companion.TRANSLATIONS_RESOURCE
import com.app.builder.domain.user.User

/**
 * Gateway implementation for seed use cases.
 *
 * @property database The database instance used to execute transactions.
 * @property authenticationUseCases Used to register the admin account.
 * @property accountUseCases Used to check whether the admin account exists.
 */
class SeedGateway(
    private val database: R2dbcDatabase,
    private val authenticationUseCases: AuthenticationUseCases,
    private val accountUseCases: AccountUseCases
): SeedUseCases {

    override suspend fun seed(): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val uuid = Env.adminUuid?.toUuid()
        val username = Env.adminUsername
        val password = Env.adminPassword
        if (uuid == null || username.isNullOrBlank() || password.isNullOrBlank()) error(message = "Missing admin configurations")

        val outcomes = buildList {
            add(element = seedAdmin(uuid = uuid, username = username, password = password))
            add(element = seedTranslationsResource())
            add(element = seedRolesResource())
            if (Env.developmentMode) add(element = seedEntitiesResource())
        }
        if (outcomes.all { it is Outcome.Success }) Outcome.Success(data = Unit) else Outcome.Error
    }

    /**
     * Registers the admin account with write permission on every entity type when no account exists for [uuid], leaving an existing account unchanged.
     *
     * @param uuid The unique identifier of the admin user.
     * @param username The login username of the admin account, which is also its name.
     * @param password The login password of the admin account.
     * @return [Outcome.Success] when the account was registered or already exists, or [Outcome.Error] when the operation failed.
     */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal suspend fun seedAdmin(uuid: Uuid, username: String, password: String): Outcome<Unit> {
        when (accountUseCases.getAccount(userUuid = uuid)) {
            is Outcome.Success -> {
                Telemetry.info(tag = TAG, message = "Admin account already exists")
                return Outcome.Success(data = Unit)
            }

            Outcome.NotFound -> Unit

            else -> {
                Telemetry.error(tag = TAG, message = "Unable to check the admin account")
                return Outcome.Error
            }
        }

        val now = now()
        val user = User(
            uuid = uuid,
            modifiedAt = now,
            deletedAt = null,
            name = username,
            avatar = null
        )
        val account = Account(
            userUuid = uuid,
            modifiedAt = now,
            deletedAt = null,
            username = username,
            permissions = fullPermissions
        )
        if (authenticationUseCases.register(registrationForm = RegistrationForm(user = user, account = account, password = password)) == RegisterOutcome.Success) {
            Telemetry.info(tag = TAG, message = "Admin account created")
            return Outcome.Success(data = Unit)
        }
        Telemetry.error(tag = TAG, message = "Admin account not created")
        return Outcome.Error
    }

    /**
     * Inserts the translations whose language and key are not stored yet.
     *
     * @param translations The translations to seed.
     * @return [Outcome.Success] when persisted, or [Outcome.Error] when the operation failed.
     */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal suspend fun seedTranslations(translations: List<Translation>): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            val stored = TranslationTable
                .select(TranslationTable.languageIso, TranslationTable.key)
                .toList()
                .map { it[TranslationTable.languageIso] to it[TranslationTable.key] }
                .toSet()
            val missing = translations
                .distinctBy { it.languageIso to it.key }
                .filter { (it.languageIso to it.key) !in stored }
            TranslationTable.batchInsert(data = missing, shouldReturnGeneratedValues = false) { translation ->
                this[TranslationTable.languageIso] = translation.languageIso
                this[TranslationTable.key] = translation.key
                this[TranslationTable.modifiedAt] = translation.modifiedAt
                this[TranslationTable.value] = translation.value
            }
            Outcome.Success(data = Unit)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to seed translations", throwable = it)
            Outcome.Error
        }
    }

    /**
     * Inserts the roles only when the role table is empty. A deleted role still counts as a stored role.
     *
     * @param roles The roles to seed.
     * @return [Outcome.Success] when the roles were inserted or when the table already had a role, or [Outcome.Error] when the operation failed.
     */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal suspend fun seedRoles(roles: List<Role>): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        database.safeTransaction {
            if (RoleTable.select(RoleTable.uuid).limit(count = 1).toList().isEmpty()) RoleTable.batchInsert(data = roles.distinctBy { it.uuid }, shouldReturnGeneratedValues = false) { role ->
                this[RoleTable.uuid] = role.uuid
                this[RoleTable.createdAt] = role.createdAt
                this[RoleTable.modifiedAt] = role.modifiedAt
                this[RoleTable.receivedAt] = now()
                this[RoleTable.deletedAt] = role.deletedAt
                this[RoleTable.name] = role.name
                this[RoleTable.description] = role.description
                this[RoleTable.permissions] = encode(value = role.permissions).orEmpty()
            }
            Outcome.Success(data = Unit)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to seed roles", throwable = it)
            Outcome.Error
        }
    }

    /**
     * Inserts the entities of a seed that are not stored yet, all of them or none.
     * An account is skipped when its user already has one or its username is taken.
     *
     * @param seed The seed to store.
     * @return [Outcome.Success] when persisted, or [Outcome.Error] when the operation failed.
     */
    @VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
    internal suspend fun seedEntities(seed: Seed): Outcome<Unit> = withContext(context = Dispatcher.IO) {
        val passwordHashes = seed.registrations.associate { registration ->
            registration.account.userUuid to (hashPassword(password = registration.password) ?: return@withContext Outcome.Error)
        }

        database.safeTransaction {
            insertMissingUsers(users = seed.users + seed.registrations.map { it.user })
            insertMissingAccounts(registrations = seed.registrations, passwordHashes = passwordHashes)
            insertMissingTasks(tasks = seed.tasks)
            insertMissingFiles(files = seed.files)
            insertMissingTimePunches(timePunches = seed.timePunches)
            insertMissingDeviceLocations(deviceLocations = seed.deviceLocations)
            insertMissingEquipments(equipments = seed.equipments)
            insertMissingBuildings(buildings = seed.buildings)
            insertMissingMaterials(materials = seed.materials)
            insertMissingBuildingEquipments(buildingEquipments = seed.buildingEquipments)
            insertMissingBuildingMaterials(buildingMaterials = seed.buildingMaterials)
            insertMissingBuildingUsers(buildingUsers = seed.buildingUsers)
            insertMissingEquipmentUsers(equipmentUsers = seed.equipmentUsers)
            insertMissingRegistries(registries = seed.registries)
            insertMissingRegisteredCodes(registeredCodes = seed.registeredCodes)
            insertMissingNotificationPreferences(notificationPreferences = seed.notificationPreferences)
            Outcome.Success(data = Unit)
        }.getOrElse {
            Telemetry.error(tag = TAG, message = "Unable to seed entities", throwable = it)
            Outcome.Error
        }
    }

    /**
     * Seeds the translations of the [TRANSLATIONS_RESOURCE] file.
     *
     * @return [Outcome.Success] when persisted, or [Outcome.Error] when the file can't be loaded or the operation failed.
     */
    private suspend fun seedTranslationsResource(): Outcome<Unit> {
        val translations = readResource(path = TRANSLATIONS_RESOURCE)
            ?.let { decodeTranslations(value = it) }
            ?: run {
                Telemetry.error(tag = TAG, message = "Unable to load the translations file")
                return Outcome.Error
            }

        return seedTranslations(translations = translations).also {
            if (it is Outcome.Success) Telemetry.info(tag = TAG, message = "Translations seeded")
        }
    }

    /**
     * Seeds the roles of the [ROLES_RESOURCE] file.
     *
     * @return [Outcome.Success] when persisted, or [Outcome.Error] when the file can't be loaded or the operation failed.
     */
    private suspend fun seedRolesResource(): Outcome<Unit> {
        val roles = readResource(path = ROLES_RESOURCE)?.let { decode<List<Role>>(value = it) } ?: run {
            Telemetry.error(tag = TAG, message = "Unable to load the roles file")
            return Outcome.Error
        }

        return seedRoles(roles = roles).also {
            if (it is Outcome.Success) Telemetry.info(tag = TAG, message = "Roles seeded")
        }
    }

    /**
     * Seeds the entities of the [SEED_RESOURCE] file.
     * Every time of the file is moved forward by the whole days between its [Seed.referenceTime] and now.
     *
     * @return [Outcome.Success] when persisted, or [Outcome.Error] when the file can't be loaded or the operation failed.
     */
    private suspend fun seedEntitiesResource(): Outcome<Unit> {
        val seed = readResource(path = SEED_RESOURCE)
            ?.let { resource ->
                val days = decode<Seed>(value = resource)?.referenceTime?.let { (now() - it).inWholeDays } ?: 0L
                decode<Seed>(value = resource.shiftTimes(days = days))
            } ?: run {
            Telemetry.error(tag = TAG, message = "Unable to load the seed file")
            return Outcome.Error
        }

        return seedEntities(seed = seed).also {
            if (it is Outcome.Success) Telemetry.info(tag = TAG, message = "Entities seeded")
        }
    }

    /**
     * Moves every UTC timestamp written in this text, to the second, by a number of days.
     *
     * @receiver The text holding the timestamps.
     * @param days The days to add to each timestamp.
     * @return The text with each timestamp moved.
     */
    private fun String.shiftTimes(days: Long): String =
        if (days == 0L) this else TIMESTAMP.replace(input = this) { (Instant.parse(input = it.value) + days.days).toString() }

    /**
     * Inserts the users whose UUID is not stored yet, keeping the first of the users that share an UUID.
     *
     * @param users The users to insert.
     */
    private suspend fun insertMissingUsers(users: List<User>) {
        UserTable.insertMissing(uuid = UserTable.uuid, entities = users, uuidOf = { it.uuid }) { user ->
            this[UserTable.uuid] = user.uuid
            this[UserTable.createdAt] = user.createdAt
            this[UserTable.modifiedAt] = user.modifiedAt
            this[UserTable.receivedAt] = now()
            this[UserTable.deletedAt] = user.deletedAt
            this[UserTable.name] = user.name
            this[UserTable.avatar] = user.avatar
        }
    }

    /**
     * Inserts the accounts whose user has no account and whose username is not stored yet.
     *
     * @param registrations The registrations holding the accounts to insert.
     * @param passwordHashes The hashed password of each account, by the UUID of its user.
     */
    private suspend fun insertMissingAccounts(registrations: List<RegistrationForm>, passwordHashes: Map<Uuid, String>) {
        val stored = UserAccountTable
            .select(UserAccountTable.userUuid, UserAccountTable.username)
            .toList()
        val storedUserUuids = stored.map { it[UserAccountTable.userUuid] }.toSet()
        val storedUsernames = stored.map { it[UserAccountTable.username] }.toSet()
        val missing = registrations
            .map { it.account }
            .distinctBy { it.userUuid }
            .distinctBy { it.username }
            .filter { it.userUuid !in storedUserUuids && it.username !in storedUsernames }
        UserAccountTable.batchInsert(data = missing, shouldReturnGeneratedValues = false) { account ->
            this[UserAccountTable.userUuid] = account.userUuid
            this[UserAccountTable.modifiedAt] = account.modifiedAt
            this[UserAccountTable.receivedAt] = now()
            this[UserAccountTable.deletedAt] = account.deletedAt
            this[UserAccountTable.username] = account.username
            this[UserAccountTable.passwordHash] = passwordHashes.getValue(key = account.userUuid)
            this[UserAccountTable.permissions] = encode(value = account.permissions).orEmpty()
            this[UserAccountTable.loginMethods] = encode(value = account.loginMethods).orEmpty()
            this[UserAccountTable.minTagLoginTier] = account.minTagLoginTier.name
        }
    }

    /**
     * Inserts the tasks whose UUID is not stored yet, keeping the first of the tasks that share an UUID.
     *
     * @param tasks The tasks to insert.
     */
    private suspend fun insertMissingTasks(tasks: List<Task>) {
        TaskTable.insertMissing(uuid = TaskTable.uuid, entities = tasks, uuidOf = { it.uuid }) { task ->
            this[TaskTable.uuid] = task.uuid
            this[TaskTable.createdAt] = task.createdAt
            this[TaskTable.modifiedAt] = task.modifiedAt
            this[TaskTable.receivedAt] = now()
            this[TaskTable.deletedAt] = task.deletedAt
            this[TaskTable.title] = task.title
            this[TaskTable.description] = task.description
            this[TaskTable.state] = task.state.name
            this[TaskTable.userUuid] = task.userUuid
        }
    }

    /**
     * Inserts the files whose UUID is not stored yet, keeping the first of the files that share an UUID.
     *
     * @param files The files to insert.
     */
    private suspend fun insertMissingFiles(files: List<FileMetadata>) {
        FileTable.insertMissing(uuid = FileTable.uuid, entities = files, uuidOf = { it.uuid }) { file ->
            this[FileTable.uuid] = file.uuid
            this[FileTable.createdAt] = file.createdAt
            this[FileTable.modifiedAt] = file.modifiedAt
            this[FileTable.receivedAt] = now()
            this[FileTable.deletedAt] = file.deletedAt
            this[FileTable.name] = file.name
            this[FileTable.contentType] = file.contentType
            this[FileTable.checksum] = file.checksum
            this[FileTable.size] = file.size
            this[FileTable.public] = file.public
            this[FileTable.userUuid] = file.userUuid
        }
    }

    /**
     * Inserts the time punches whose UUID is not stored yet, keeping the first of the time punches that share an UUID.
     *
     * @param timePunches The time punches to insert.
     */
    private suspend fun insertMissingTimePunches(timePunches: List<TimePunch>) {
        TimePunchTable.insertMissing(uuid = TimePunchTable.uuid, entities = timePunches, uuidOf = { it.uuid }) { timePunch ->
            this[TimePunchTable.uuid] = timePunch.uuid
            this[TimePunchTable.createdAt] = timePunch.createdAt
            this[TimePunchTable.modifiedAt] = timePunch.modifiedAt
            this[TimePunchTable.receivedAt] = now()
            this[TimePunchTable.deletedAt] = timePunch.deletedAt
            this[TimePunchTable.userUuid] = timePunch.userUuid
            this[TimePunchTable.time] = timePunch.time
            this[TimePunchTable.punchSource] = timePunch.source.name
            this[TimePunchTable.deviceLocationUuid] = timePunch.deviceLocationUuid
            this[TimePunchTable.warning] = timePunch.warning?.name
        }
    }

    /**
     * Inserts the device location fixes whose UUID is not stored yet, keeping the first of the device location fixes that share an UUID.
     *
     * @param deviceLocations The device location fixes to insert.
     */
    private suspend fun insertMissingDeviceLocations(deviceLocations: List<DeviceLocation>) {
        DeviceLocationTable.insertMissing(uuid = DeviceLocationTable.uuid, entities = deviceLocations, uuidOf = { it.uuid }) { deviceLocation ->
            this[DeviceLocationTable.uuid] = deviceLocation.uuid
            this[DeviceLocationTable.createdAt] = deviceLocation.createdAt
            this[DeviceLocationTable.modifiedAt] = deviceLocation.modifiedAt
            this[DeviceLocationTable.receivedAt] = now()
            this[DeviceLocationTable.deletedAt] = deviceLocation.deletedAt
            this[DeviceLocationTable.userUuid] = deviceLocation.userUuid
            this[DeviceLocationTable.provider] = deviceLocation.provider
            this[DeviceLocationTable.fixTime] = deviceLocation.fixTime
            this[DeviceLocationTable.deviceTime] = deviceLocation.deviceTime
            this[DeviceLocationTable.latitude] = deviceLocation.latitude
            this[DeviceLocationTable.longitude] = deviceLocation.longitude
            this[DeviceLocationTable.altitude] = deviceLocation.altitude
            this[DeviceLocationTable.accuracy] = deviceLocation.accuracy
            this[DeviceLocationTable.bearing] = deviceLocation.bearing
            this[DeviceLocationTable.speed] = deviceLocation.speed
        }
    }

    /**
     * Inserts the equipments whose UUID is not stored yet, keeping the first of the equipments that share an UUID.
     *
     * @param equipments The equipments to insert.
     */
    private suspend fun insertMissingEquipments(equipments: List<Equipment>) {
        EquipmentTable.insertMissing(uuid = EquipmentTable.uuid, entities = equipments, uuidOf = { it.uuid }) { equipment ->
            this[EquipmentTable.uuid] = equipment.uuid
            this[EquipmentTable.createdAt] = equipment.createdAt
            this[EquipmentTable.modifiedAt] = equipment.modifiedAt
            this[EquipmentTable.receivedAt] = now()
            this[EquipmentTable.deletedAt] = equipment.deletedAt
            this[EquipmentTable.name] = equipment.name
            this[EquipmentTable.description] = equipment.description
            this[EquipmentTable.status] = equipment.status.name
        }
    }

    /**
     * Inserts the buildings whose UUID is not stored yet, keeping the first of the buildings that share an UUID.
     *
     * @param buildings The buildings to insert.
     */
    private suspend fun insertMissingBuildings(buildings: List<Building>) {
        BuildingTable.insertMissing(uuid = BuildingTable.uuid, entities = buildings, uuidOf = { it.uuid }) { building ->
            this[BuildingTable.uuid] = building.uuid
            this[BuildingTable.createdAt] = building.createdAt
            this[BuildingTable.modifiedAt] = building.modifiedAt
            this[BuildingTable.receivedAt] = now()
            this[BuildingTable.deletedAt] = building.deletedAt
            this[BuildingTable.name] = building.name
            this[BuildingTable.description] = building.description
            this[BuildingTable.address] = building.address
            this[BuildingTable.latitude] = building.latitude
            this[BuildingTable.longitude] = building.longitude
        }
    }

    /**
     * Inserts the materials whose UUID is not stored yet, keeping the first of the materials that share an UUID.
     *
     * @param materials The materials to insert.
     */
    private suspend fun insertMissingMaterials(materials: List<Material>) {
        MaterialTable.insertMissing(uuid = MaterialTable.uuid, entities = materials, uuidOf = { it.uuid }) { material ->
            this[MaterialTable.uuid] = material.uuid
            this[MaterialTable.createdAt] = material.createdAt
            this[MaterialTable.modifiedAt] = material.modifiedAt
            this[MaterialTable.receivedAt] = now()
            this[MaterialTable.deletedAt] = material.deletedAt
            this[MaterialTable.name] = material.name
            this[MaterialTable.description] = material.description
        }
    }

    /**
     * Inserts the links between buildings and equipments whose UUID is not stored yet, keeping the first of the links between buildings and equipments that share an UUID.
     *
     * @param buildingEquipments The links between buildings and equipments to insert.
     */
    private suspend fun insertMissingBuildingEquipments(buildingEquipments: List<BuildingEquipment>) {
        BuildingEquipmentTable.insertMissing(uuid = BuildingEquipmentTable.uuid, entities = buildingEquipments, uuidOf = { it.uuid }) { buildingEquipment ->
            this[BuildingEquipmentTable.uuid] = buildingEquipment.uuid
            this[BuildingEquipmentTable.createdAt] = buildingEquipment.createdAt
            this[BuildingEquipmentTable.modifiedAt] = buildingEquipment.modifiedAt
            this[BuildingEquipmentTable.receivedAt] = now()
            this[BuildingEquipmentTable.deletedAt] = buildingEquipment.deletedAt
            this[BuildingEquipmentTable.buildingUuid] = buildingEquipment.buildingUuid
            this[BuildingEquipmentTable.equipmentUuid] = buildingEquipment.equipmentUuid
        }
    }

    /**
     * Inserts the links between buildings and materials whose UUID is not stored yet, keeping the first of the links between buildings and materials that share an UUID.
     *
     * @param buildingMaterials The links between buildings and materials to insert.
     */
    private suspend fun insertMissingBuildingMaterials(buildingMaterials: List<BuildingMaterial>) {
        BuildingMaterialTable.insertMissing(uuid = BuildingMaterialTable.uuid, entities = buildingMaterials, uuidOf = { it.uuid }) { buildingMaterial ->
            this[BuildingMaterialTable.uuid] = buildingMaterial.uuid
            this[BuildingMaterialTable.createdAt] = buildingMaterial.createdAt
            this[BuildingMaterialTable.modifiedAt] = buildingMaterial.modifiedAt
            this[BuildingMaterialTable.receivedAt] = now()
            this[BuildingMaterialTable.deletedAt] = buildingMaterial.deletedAt
            this[BuildingMaterialTable.buildingUuid] = buildingMaterial.buildingUuid
            this[BuildingMaterialTable.materialUuid] = buildingMaterial.materialUuid
            this[BuildingMaterialTable.quantity] = buildingMaterial.quantity
        }
    }

    /**
     * Inserts the links between buildings and users whose UUID is not stored yet, keeping the first of the links between buildings and users that share an UUID.
     *
     * @param buildingUsers The links between buildings and users to insert.
     */
    private suspend fun insertMissingBuildingUsers(buildingUsers: List<BuildingUser>) {
        BuildingUserTable.insertMissing(uuid = BuildingUserTable.uuid, entities = buildingUsers, uuidOf = { it.uuid }) { buildingUser ->
            this[BuildingUserTable.uuid] = buildingUser.uuid
            this[BuildingUserTable.createdAt] = buildingUser.createdAt
            this[BuildingUserTable.modifiedAt] = buildingUser.modifiedAt
            this[BuildingUserTable.receivedAt] = now()
            this[BuildingUserTable.deletedAt] = buildingUser.deletedAt
            this[BuildingUserTable.buildingUuid] = buildingUser.buildingUuid
            this[BuildingUserTable.userUuid] = buildingUser.userUuid
        }
    }

    /**
     * Inserts the links between equipments and users whose UUID is not stored yet, keeping the first of the links between equipments and users that share an UUID.
     *
     * @param equipmentUsers The links between equipments and users to insert.
     */
    private suspend fun insertMissingEquipmentUsers(equipmentUsers: List<EquipmentUser>) {
        EquipmentUserTable.insertMissing(uuid = EquipmentUserTable.uuid, entities = equipmentUsers, uuidOf = { it.uuid }) { equipmentUser ->
            this[EquipmentUserTable.uuid] = equipmentUser.uuid
            this[EquipmentUserTable.createdAt] = equipmentUser.createdAt
            this[EquipmentUserTable.modifiedAt] = equipmentUser.modifiedAt
            this[EquipmentUserTable.receivedAt] = now()
            this[EquipmentUserTable.deletedAt] = equipmentUser.deletedAt
            this[EquipmentUserTable.equipmentUuid] = equipmentUser.equipmentUuid
            this[EquipmentUserTable.userUuid] = equipmentUser.userUuid
        }
    }

    /**
     * Inserts the registry entries whose request UUID is not stored yet, keeping the first of the registry entries that share a request UUID.
     *
     * @param registries The registry entries to insert.
     */
    private suspend fun insertMissingRegistries(registries: List<Registry>) {
        RegistryTable.insertMissing(uuid = RegistryTable.requestUuid, entities = registries, uuidOf = { it.requestUuid }) { registry ->
            this[RegistryTable.requestUuid] = registry.requestUuid
            this[RegistryTable.requestType] = registry.requestType
            this[RegistryTable.requestUtc] = registry.requestUtc
            this[RegistryTable.requestSentUtc] = registry.requestSentUtc
            this[RegistryTable.receivedAt] = now()
            this[RegistryTable.userUuid] = registry.userUuid
            this[RegistryTable.appVersion] = registry.appVersion
            this[RegistryTable.os] = registry.os.toString()
            this[RegistryTable.osVersion] = registry.osVersion
            this[RegistryTable.brand] = registry.brand
            this[RegistryTable.model] = registry.model
            this[RegistryTable.deviceUuid] = registry.deviceUuid
            this[RegistryTable.entityUuid] = registry.entityUuid
            this[RegistryTable.entityType] = registry.entityType?.name
            this[RegistryTable.payload] = registry.payload
            this[RegistryTable.change] = registry.change?.name
        }
    }

    /**
     * Inserts the registered codes whose UUID is not stored yet, keeping the first of the registered codes that share an UUID.
     *
     * @param registeredCodes The registered codes to insert.
     */
    private suspend fun insertMissingRegisteredCodes(registeredCodes: List<RegisteredCode>) {
        RegisteredCodeTable.insertMissing(uuid = RegisteredCodeTable.uuid, entities = registeredCodes, uuidOf = { it.uuid }) { registeredCode ->
            this[RegisteredCodeTable.uuid] = registeredCode.uuid
            this[RegisteredCodeTable.createdAt] = registeredCode.createdAt
            this[RegisteredCodeTable.modifiedAt] = registeredCode.modifiedAt
            this[RegisteredCodeTable.receivedAt] = now()
            this[RegisteredCodeTable.deletedAt] = registeredCode.deletedAt
            this[RegisteredCodeTable.type] = registeredCode.type.name
            this[RegisteredCodeTable.identifier] = registeredCode.identifier
            this[RegisteredCodeTable.instruction] = registeredCode.instruction.name
            this[RegisteredCodeTable.entityType] = registeredCode.entityType.name
            this[RegisteredCodeTable.entityUuid] = registeredCode.entityUuid
            this[RegisteredCodeTable.latitude] = registeredCode.latitude
            this[RegisteredCodeTable.longitude] = registeredCode.longitude
        }
    }

    /**
     * Inserts the notification choices whose user and entity type are not stored yet, keeping the first of the choices of a user that share an entity type.
     *
     * @param notificationPreferences The notification choices of each user, by the UUID of the user.
     */
    private suspend fun insertMissingNotificationPreferences(notificationPreferences: Map<Uuid, List<NotificationPreference>>) {
        val stored = NotificationPreferenceTable
            .select(NotificationPreferenceTable.userUuid, NotificationPreferenceTable.entityType)
            .toList()
            .map { it[NotificationPreferenceTable.userUuid] to it[NotificationPreferenceTable.entityType] }
            .toSet()
        val missing = notificationPreferences
            .flatMap { [userUuid, preferences] -> preferences.distinctBy { it.entityType }.map { userUuid to it } }
            .filter { [userUuid, preference] -> (userUuid to preference.entityType.name) !in stored }
        NotificationPreferenceTable.batchInsert(data = missing, shouldReturnGeneratedValues = false) { [userUuid, preference] ->
            this[NotificationPreferenceTable.userUuid] = userUuid
            this[NotificationPreferenceTable.entityType] = preference.entityType.name
            this[NotificationPreferenceTable.shown] = preference.shown
            this[NotificationPreferenceTable.modifiedAt] = preference.modifiedAt
        }
    }

    /**
     * Inserts the entities whose UUID is not stored in this table yet, keeping the first of the entities that share a UUID.
     *
     * @receiver The table to insert into.
     * @param uuid The column identifying the rows of the table.
     * @param entities The entities to insert.
     * @param uuidOf Gets the UUID of an entity.
     * @param body Sets the columns of the row of an entity.
     */
    private suspend fun <E> Table.insertMissing(
        uuid: Column<Uuid>,
        entities: List<E>,
        uuidOf: (E) -> Uuid,
        body: BatchInsertStatement.(E) -> Unit
    ) {
        val stored = select(uuid)
            .toList()
            .map { it[uuid] }
            .toSet()
        val missing = entities
            .distinctBy(selector = uuidOf)
            .filter { uuidOf(it) !in stored }
        batchInsert(data = missing, shouldReturnGeneratedValues = false, body = body)
    }

    companion object {
        private const val TAG = "SeedGateway"

        /** Classpath location of the translations seeded into the database. */
        private const val TRANSLATIONS_RESOURCE = "static/translations.json"

        /** Classpath location of the file with the roles inserted into the database when its role table is empty. */
        private const val ROLES_RESOURCE = "static/roles.json"

        /** Classpath location of the entities seeded into the database in development mode. */
        private const val SEED_RESOURCE = "static/seed.json"

        /** Matches a UTC timestamp written to the second. */
        private val TIMESTAMP = Regex(pattern = """\d{4}-\d{2}-\d{2}T\d{2}:\d{2}:\d{2}Z""")
    }
}
