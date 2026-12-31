package com.app.builder.domain.usecase.seed

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import kotlin.time.Instant
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.platform.readResource
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.data.serializer.decode
import com.app.builder.domain.EntityType
import com.app.builder.domain.authentication.RegistrationForm
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.fullPermissions
import com.app.builder.domain.role.Role
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.authentication.LoginOutcome
import com.app.builder.domain.usecase.registry.getAllRegistries
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.authentication
import com.app.builder.test.successData
import com.app.builder.test.unstamped

class SeedUseCasesTest: TestCase() {

    /** A user without an account. */
    private val seedUser = FakeData.user.copy(uuid = uuid(), name = "Seed User")

    /** A user with an account. */
    private val seedRegistration: RegistrationForm = FakeData.registrationForm(username = "seed", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly))

    /** A notification choice of [seedUser]. */
    private val seedPreference = NotificationPreference(entityType = EntityType.TASK, shown = false, modifiedAt = FakeData.task.modifiedAt)

    /** A seed holding one entity of each kind. */
    private val seed = Seed(
        users = listOf(element = seedUser),
        registrations = listOf(element = seedRegistration),
        tasks = listOf(element = FakeData.task),
        files = listOf(element = FakeData.file),
        timePunches = listOf(element = FakeData.timePunch.copy(deviceLocationUuid = FakeData.deviceLocation.uuid, warning = TimePunch.Warning.OUT_OF_PLACE)),
        deviceLocations = listOf(element = FakeData.deviceLocation),
        equipments = listOf(element = FakeData.equipment),
        buildings = listOf(element = FakeData.building),
        materials = listOf(element = FakeData.material),
        buildingEquipments = listOf(element = FakeData.buildingEquipment),
        buildingMaterials = listOf(element = FakeData.buildingMaterial),
        buildingUsers = listOf(element = FakeData.buildingUser),
        equipmentUsers = listOf(element = FakeData.equipmentUser),
        registries = listOf(element = FakeData.registry),
        registeredCodes = listOf(element = FakeData.registeredCode),
        notificationPreferences = mapOf(seedUser.uuid to listOf(element = seedPreference))
    )

    /** Verifies that seeding the admin account registers an account granted every action of every permission type that can log in. */
    @Test
    fun seedAdmin() = runServerTest {
        val useCases = dependency.get().useCases
        val uuid = uuid()

        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedAdmin(uuid = uuid, username = "admin_seed", password = "admin_password_1"))

        val account = useCases.accountUseCases.getAccount(userUuid = uuid).successData()
        assertEquals(expected = "admin_seed", actual = account.username)
        assertEquals(expected = fullPermissions, actual = account.permissions)
        assertEquals(expected = "admin_seed", actual = useCases.userUseCases.getUser(uuid = uuid).successData().name)
        assertEquals(expected = account.unstamped(), actual = useCases.authenticationUseCases.login(credentials = UserCredentials(username = "admin_seed", password = "admin_password_1")).authentication().account.unstamped())
    }

    /** Verifies that seeding a stored admin account leaves its permissions, disabled state and password unchanged. */
    @Test
    fun seedAdminLeavesAStoredAccountUnchanged() = runServerTest {
        val useCases = dependency.get().useCases
        val uuid = uuid()
        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedAdmin(uuid = uuid, username = "admin_seed", password = "admin_password_1"))
        val account = useCases.accountUseCases.getAccount(userUuid = uuid).successData()
        assertIs<Outcome.Success<Unit>>(value = useCases.accountUseCases.upsertAccount(account = account.copy(deletedAt = now(), permissions = emptyMap())))
        val changed = useCases.accountUseCases.getAccount(userUuid = uuid).successData()

        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedAdmin(uuid = uuid, username = "admin_seed", password = "admin_password_2"))

        assertEquals(expected = changed, actual = useCases.accountUseCases.getAccount(userUuid = uuid).successData())
        assertIs<Outcome.Success<Unit>>(value = useCases.accountUseCases.upsertAccount(account = changed.copy(deletedAt = null)))
        assertIs<LoginOutcome.Success>(value = useCases.authenticationUseCases.login(credentials = UserCredentials(username = "admin_seed", password = "admin_password_1")))
    }

    /** Verifies that seeding an admin account whose username belongs to the account of another user reports [Outcome.Error] and stores no account. */
    @Test
    fun seedAdminWithTakenUsername() = runServerTest {
        val useCases = dependency.get().useCases
        val uuid = uuid()

        assertEquals(expected = Outcome.Error, actual = (useCases.seedUseCases as SeedGateway).seedAdmin(uuid = uuid, username = FakeData.account.username, password = "admin_password_1"))

        assertEquals(expected = Outcome.NotFound, actual = useCases.accountUseCases.getAccount(userUuid = uuid))
    }

    /** Verifies that seeded translations are retrievable sorted by language and key. */
    @Test
    fun seedAndGetTranslations() = runServerTest {
        val useCases = dependency.get().useCases

        assertTrue(actual = useCases.translationUseCases.getTranslations().successData().isEmpty())
        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedTranslations(translations = FakeData.translations))
        assertEquals(
            expected = FakeData.translations.sortedWith(comparator = compareBy({ it.languageIso }, { it.key })),
            actual = useCases.translationUseCases.getTranslations().successData().unstamped()
        )
    }

    /** Verifies that seeding inserts only the translations that are not stored yet, keeping the stored ones unchanged. */
    @Test
    fun seedKeepsStoredTranslations() = runServerTest {
        val useCases = dependency.get().useCases
        val stored = FakeData.translations.first().copy(modifiedAt = now(), value = "edited")

        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedTranslations(translations = listOf(element = stored)))
        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedTranslations(translations = FakeData.translations))

        val translations = useCases.translationUseCases.getTranslations().successData()
        assertEquals(expected = FakeData.translations.size, actual = translations.size)
        assertEquals(expected = stored, actual = translations.single { it.languageIso == stored.languageIso && it.key == stored.key })
    }

    /** Verifies that seeding a list holding the same language and key twice stores the first one. */
    @Test
    fun seedIgnoresDuplicateTranslations() = runServerTest {
        val useCases = dependency.get().useCases
        val translation = FakeData.translations.first()

        assertEquals(
            expected = Outcome.Success(data = Unit),
            actual = (useCases.seedUseCases as SeedGateway).seedTranslations(translations = listOf(translation, translation.copy(value = "duplicate")))
        )
        assertEquals(expected = listOf(element = translation), actual = useCases.translationUseCases.getTranslations().successData().unstamped())
    }

    /** Verifies that seeded roles are stored while no role is stored, a list holding the same UUID twice storing the first one. */
    @Test
    fun seedRoles() = runServerTest {
        val useCases = dependency.get().useCases
        val roles = listOf(
            Role(name = "Reader", description = "Reads tasks", permissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly)),
            Role(name = "Admin", description = "Does everything", permissions = fullPermissions)
        )

        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedRoles(roles = roles + roles.first().copy(name = "duplicate")))

        assertEquals(
            expected = roles.toSet(),
            actual = useCases.roleUseCases.getRoles(lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped().toSet()
        )
    }

    /** Verifies that seeding roles stores none while a role is stored, even a deleted one. */
    @Test
    fun seedRolesKeepsStoredRoles() = runServerTest {
        val useCases = dependency.get().useCases
        val stored = Role(name = "Stored", deletedAt = now())
        assertIs<Outcome.Success<Unit>>(value = useCases.roleUseCases.upsertRole(role = stored))

        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedRoles(roles = listOf(element = Role(name = "Seeded"))))

        assertEquals(
            expected = listOf(element = stored),
            actual = useCases.roleUseCases.getRoles(lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = ServerConfigs.value.pageSize).successData().unstamped()
        )
    }

    /** Verifies that seeding stores every entity of the seed, and that a seeded account can log in. */
    @Test
    fun seedEntities() = runServerTest {
        val useCases = dependency.get().useCases

        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedEntities(seed = seed))

        assertEquals(expected = seedUser, actual = useCases.userUseCases.getUser(uuid = seedUser.uuid).successData().unstamped())
        assertEquals(expected = seedRegistration.user, actual = useCases.userUseCases.getUser(uuid = seedRegistration.user.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = useCases.accountUseCases.getAccount(userUuid = seedUser.uuid))
        assertEquals(expected = seedRegistration.account, actual = useCases.accountUseCases.getAccount(userUuid = seedRegistration.user.uuid).successData().unstamped())
        assertEquals(expected = seedRegistration.account, actual = useCases.authenticationUseCases.login(credentials = seedRegistration.credentials).authentication().account)
        assertEquals(expected = FakeData.task, actual = useCases.taskUseCases.getTask(uuid = FakeData.task.uuid).successData().unstamped())
        assertEquals(expected = FakeData.file, actual = useCases.fileUseCases.getFile(uuid = FakeData.file.uuid).successData().unstamped())
        assertEquals(expected = seed.timePunches.single(), actual = useCases.timePunchUseCases.getTimePunch(uuid = FakeData.timePunch.uuid).successData().unstamped())
        assertEquals(expected = FakeData.deviceLocation, actual = useCases.deviceLocationUseCases.getDeviceLocation(uuid = FakeData.deviceLocation.uuid).successData().unstamped())
        assertEquals(expected = FakeData.equipment, actual = useCases.equipmentUseCases.getEquipment(uuid = FakeData.equipment.uuid).successData().unstamped())
        assertEquals(expected = FakeData.building, actual = useCases.buildingUseCases.getBuilding(uuid = FakeData.building.uuid).successData().unstamped())
        assertEquals(expected = FakeData.material, actual = useCases.materialUseCases.getMaterial(uuid = FakeData.material.uuid).successData().unstamped())
        assertEquals(expected = FakeData.buildingEquipment, actual = useCases.buildingEquipmentUseCases.getBuildingEquipment(uuid = FakeData.buildingEquipment.uuid).successData().unstamped())
        assertEquals(expected = FakeData.buildingMaterial, actual = useCases.buildingMaterialUseCases.getBuildingMaterial(uuid = FakeData.buildingMaterial.uuid).successData().unstamped())
        assertEquals(expected = FakeData.buildingUser, actual = useCases.buildingUserUseCases.getBuildingUser(uuid = FakeData.buildingUser.uuid).successData().unstamped())
        assertEquals(expected = FakeData.equipmentUser, actual = useCases.equipmentUserUseCases.getEquipmentUser(uuid = FakeData.equipmentUser.uuid).successData().unstamped())
        assertEquals(expected = listOf(element = FakeData.registry), actual = dependency.get().useCases.registryUseCases.getAllRegistries().unstamped())
        assertEquals(expected = FakeData.registeredCode, actual = useCases.registeredCodeUseCases.getRegisteredCode(uuid = FakeData.registeredCode.uuid).successData().unstamped())
        assertEquals(expected = listOf(element = seedPreference), actual = useCases.notificationsUseCases.getPreferences(userUuid = seedUser.uuid).successData())
    }

    /** Verifies that the entities of the seed resource are stored. */
    @Test
    fun seedEntitiesOfTheSeedResource() = runServerTest {
        val useCases = dependency.get().useCases
        val resource = assertNotNull(actual = decode<Seed>(value = readResource(path = "static/seed.json").orEmpty()))

        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedEntities(seed = resource))

        val registeredCode = resource.registeredCodes.first()
        val [userUuid, preferences] = resource.notificationPreferences.entries.first()
        assertEquals(expected = registeredCode, actual = useCases.registeredCodeUseCases.getRegisteredCode(uuid = registeredCode.uuid).successData().unstamped())
        assertEquals(expected = preferences.toSet(), actual = useCases.notificationsUseCases.getPreferences(userUuid = userUuid).successData().toSet())
    }

    /** Verifies that seeding inserts only the entities that are not stored yet, keeping the stored ones unchanged. */
    @Test
    fun seedKeepsStoredEntities() = runServerTest {
        val useCases = dependency.get().useCases
        val stored = FakeData.building.copy(name = "edited")
        assertIs<Outcome.Success<Unit>>(value = useCases.buildingUseCases.upsertBuilding(building = stored))

        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedEntities(seed = seed))
        assertEquals(expected = Outcome.Success(data = Unit), actual = (useCases.seedUseCases as SeedGateway).seedEntities(seed = seed))

        assertEquals(expected = stored, actual = useCases.buildingUseCases.getBuilding(uuid = stored.uuid).successData().unstamped())
        assertEquals(expected = FakeData.task, actual = useCases.taskUseCases.getTask(uuid = FakeData.task.uuid).successData().unstamped())
        assertEquals(expected = listOf(element = FakeData.registry), actual = dependency.get().useCases.registryUseCases.getAllRegistries().unstamped())
        assertEquals(expected = listOf(element = seedPreference), actual = useCases.notificationsUseCases.getPreferences(userUuid = seedUser.uuid).successData())
    }

    /** Verifies that seeding keeps a stored notification choice and the first of the choices of a user that share an entity type. */
    @Test
    fun seedKeepsStoredNotificationPreferences() = runServerTest {
        val useCases = dependency.get().useCases
        val stored = seedPreference.copy(shown = true)
        val other = NotificationPreference(entityType = EntityType.BUILDING, shown = false, modifiedAt = FakeData.task.modifiedAt)
        assertIs<Outcome.Success<Unit>>(value = useCases.userUseCases.upsertUser(user = seedUser))
        assertIs<Outcome.Success<NotificationPreference>>(value = useCases.notificationsUseCases.setPreference(userUuid = seedUser.uuid, preference = stored))

        assertEquals(
            expected = Outcome.Success(data = Unit),
            actual = (useCases.seedUseCases as SeedGateway).seedEntities(
                seed = Seed(notificationPreferences = mapOf(seedUser.uuid to listOf(seedPreference, other, other.copy(shown = true))))
            )
        )

        assertEquals(expected = setOf(stored, other), actual = useCases.notificationsUseCases.getPreferences(userUuid = seedUser.uuid).successData().toSet())
    }

    /** Verifies that seeding a list holding the same UUID twice stores the first one. */
    @Test
    fun seedIgnoresDuplicateEntities() = runServerTest {
        val useCases = dependency.get().useCases

        assertEquals(
            expected = Outcome.Success(data = Unit),
            actual = (useCases.seedUseCases as SeedGateway).seedEntities(seed = Seed(tasks = listOf(FakeData.task, FakeData.task.copy(title = "duplicate"))))
        )
        assertEquals(expected = FakeData.task, actual = useCases.taskUseCases.getTask(uuid = FakeData.task.uuid).successData().unstamped())
    }

    /** Verifies that seeding skips the account of a user that already has one and the account whose username is taken, storing their users. */
    @Test
    fun seedSkipsStoredAccounts() = runServerTest {
        val useCases = dependency.get().useCases
        val sameUser = FakeData.registrationForm.copy(account = FakeData.account.copy(username = "renamed"))
        val sameUsername = FakeData.registrationForm(username = FakeData.account.username, permissions = emptyMap())

        assertEquals(
            expected = Outcome.Success(data = Unit),
            actual = (useCases.seedUseCases as SeedGateway).seedEntities(seed = Seed(registrations = listOf(sameUser, sameUsername)))
        )

        assertEquals(expected = FakeData.account, actual = useCases.accountUseCases.getAccount(userUuid = FakeData.user.uuid).successData().unstamped())
        assertEquals(expected = sameUsername.user, actual = useCases.userUseCases.getUser(uuid = sameUsername.user.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = useCases.accountUseCases.getAccount(userUuid = sameUsername.user.uuid))
    }

    /** Verifies that when the database fails, its writes report [Outcome.Error]. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val seedUseCases = dependency.get().useCases.seedUseCases as SeedGateway
        database.get().reset()

        listOf(
            "seed" to seedUseCases.seed(),
            "seedAdmin" to seedUseCases.seedAdmin(uuid = uuid(), username = "admin_seed", password = "admin_password_1"),
            "seedTranslations" to seedUseCases.seedTranslations(translations = FakeData.translations),
            "seedRoles" to seedUseCases.seedRoles(roles = listOf(element = Role(name = "Seeded"))),
            "seedEntities" to seedUseCases.seedEntities(seed = seed)
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }
}
