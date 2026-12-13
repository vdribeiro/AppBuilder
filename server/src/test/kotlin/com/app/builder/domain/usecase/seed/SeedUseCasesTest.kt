package com.app.builder.domain.usecase.seed

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.domain.Account
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.RegistrationForm
import com.app.builder.domain.UserCredentials
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.account.AccountUseCases
import com.app.builder.domain.usecase.authentication.LoginOutcome
import com.app.builder.domain.usecase.notification.Author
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
    private val seedRegistration: RegistrationForm = FakeData.registrationForm(username = "seed", permissions = mapOf(PermissionType.TASK to Permission.READ))

    /** A seed holding one entity of each kind. */
    private val seed = Seed(
        users = listOf(element = seedUser),
        registrations = listOf(element = seedRegistration),
        tasks = listOf(element = FakeData.task),
        timePunches = listOf(element = FakeData.timePunch.copy(deviceLocationUuid = FakeData.deviceLocation.uuid)),
        deviceLocations = listOf(element = FakeData.deviceLocation),
        equipments = listOf(element = FakeData.equipment),
        buildings = listOf(element = FakeData.building),
        materials = listOf(element = FakeData.material),
        buildingEquipments = listOf(element = FakeData.buildingEquipment),
        buildingMaterials = listOf(element = FakeData.buildingMaterial),
        buildingUsers = listOf(element = FakeData.buildingUser),
        equipmentUsers = listOf(element = FakeData.equipmentUser),
        registries = listOf(element = FakeData.registry)
    )

    /** Verifies that seeding the super user registers an account with write permission on every entity type that can log in. */
    @Test
    fun seedSuperUser() = runServerTest {
        val useCases = dependency.get().useCases
        val uuid = uuid()

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.seedUseCases.seedSuperUser(uuid = uuid, username = "su", password = "su_password_1"))

        val account = useCases.accountUseCases.getAccount(userUuid = uuid).successData()
        assertEquals(expected = "su", actual = account.username)
        assertEquals(expected = PermissionType.entries.associateWith { Permission.WRITE }, actual = account.permissions)
        assertEquals(expected = "su", actual = useCases.userUseCases.getUser(uuid = uuid).successData().name)
        assertEquals(expected = account.unstamped(), actual = useCases.authenticationUseCases.login(credentials = UserCredentials(username = "su", password = "su_password_1")).authentication().account.unstamped())
    }

    /** Verifies that seeding a stored super user restores its permissions, keeping its password. */
    @Test
    fun seedSuperUserRestoresPermissions() = runServerTest {
        val useCases = dependency.get().useCases
        val uuid = uuid()
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.seedUseCases.seedSuperUser(uuid = uuid, username = "su", password = "su_password_1"))
        val account = useCases.accountUseCases.getAccount(userUuid = uuid).successData()
        assertIs<Outcome.Success<Unit>>(value = useCases.accountUseCases.upsertAccount(account = account.copy(permissions = emptyMap())))

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.seedUseCases.seedSuperUser(uuid = uuid, username = "su", password = "su_password_2"))

        assertEquals(expected = account.permissions, actual = useCases.accountUseCases.getAccount(userUuid = uuid).successData().permissions)
        assertIs<LoginOutcome.Success>(value = useCases.authenticationUseCases.login(credentials = UserCredentials(username = "su", password = "su_password_1")))
    }

    /** Verifies that seeding a stored super user whose account is disabled activates it again. */
    @Test
    fun seedSuperUserActivatesADisabledAccount() = runServerTest {
        val useCases = dependency.get().useCases
        val uuid = uuid()
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.seedUseCases.seedSuperUser(uuid = uuid, username = "su", password = "su_password_1"))
        val account = useCases.accountUseCases.getAccount(userUuid = uuid).successData()
        assertIs<Outcome.Success<Unit>>(value = useCases.accountUseCases.upsertAccount(account = account.copy(deletedAt = now())))

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.seedUseCases.seedSuperUser(uuid = uuid, username = "su", password = "su_password_1"))

        val seeded = useCases.accountUseCases.getAccount(userUuid = uuid).successData()
        assertNull(actual = seeded.deletedAt)
        assertEquals(expected = account.permissions, actual = seeded.permissions)
    }

    /** Verifies that seeding a super user whose username belongs to the account of another user reports [Outcome.Error] and stores no account. */
    @Test
    fun seedSuperUserWithTakenUsername() = runServerTest {
        val useCases = dependency.get().useCases
        val uuid = uuid()

        assertEquals(expected = Outcome.Error, actual = useCases.seedUseCases.seedSuperUser(uuid = uuid, username = FakeData.account.username, password = "su_password_1"))

        assertEquals(expected = Outcome.NotFound, actual = useCases.accountUseCases.getAccount(userUuid = uuid))
    }

    /** Verifies that seeded translations are retrievable sorted by language and key. */
    @Test
    fun seedAndGetTranslations() = runServerTest {
        val useCases = dependency.get().useCases

        assertTrue(actual = useCases.translationUseCases.getTranslations().successData().isEmpty())
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.seedUseCases.seedTranslations(translations = FakeData.translations))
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

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.seedUseCases.seedTranslations(translations = listOf(element = stored)))
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.seedUseCases.seedTranslations(translations = FakeData.translations))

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
            actual = useCases.seedUseCases.seedTranslations(translations = listOf(translation, translation.copy(value = "duplicate")))
        )
        assertEquals(expected = listOf(element = translation), actual = useCases.translationUseCases.getTranslations().successData().unstamped())
    }

    /** Verifies that seeding stores every entity of the seed, and that a seeded account can log in. */
    @Test
    fun seedEntities() = runServerTest {
        val useCases = dependency.get().useCases

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.seedUseCases.seedEntities(seed = seed))

        assertEquals(expected = seedUser, actual = useCases.userUseCases.getUser(uuid = seedUser.uuid).successData().unstamped())
        assertEquals(expected = seedRegistration.user, actual = useCases.userUseCases.getUser(uuid = seedRegistration.user.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = useCases.accountUseCases.getAccount(userUuid = seedUser.uuid))
        assertEquals(expected = seedRegistration.account, actual = useCases.accountUseCases.getAccount(userUuid = seedRegistration.user.uuid).successData().unstamped())
        assertEquals(expected = seedRegistration.account, actual = useCases.authenticationUseCases.login(credentials = seedRegistration.credentials).authentication().account)
        assertEquals(expected = FakeData.task, actual = useCases.taskUseCases.getTask(uuid = FakeData.task.uuid).successData().unstamped())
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
    }

    /** Verifies that seeding inserts only the entities that are not stored yet, keeping the stored ones unchanged. */
    @Test
    fun seedKeepsStoredEntities() = runServerTest {
        val useCases = dependency.get().useCases
        val stored = FakeData.building.copy(name = "edited")
        assertIs<Outcome.Success<Unit>>(value = useCases.buildingUseCases.upsertBuilding(building = stored))

        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.seedUseCases.seedEntities(seed = seed))
        assertEquals(expected = Outcome.Success(data = Unit), actual = useCases.seedUseCases.seedEntities(seed = seed))

        assertEquals(expected = stored, actual = useCases.buildingUseCases.getBuilding(uuid = stored.uuid).successData().unstamped())
        assertEquals(expected = FakeData.task, actual = useCases.taskUseCases.getTask(uuid = FakeData.task.uuid).successData().unstamped())
        assertEquals(expected = listOf(element = FakeData.registry), actual = dependency.get().useCases.registryUseCases.getAllRegistries().unstamped())
    }

    /** Verifies that seeding a list holding the same UUID twice stores the first one. */
    @Test
    fun seedIgnoresDuplicateEntities() = runServerTest {
        val useCases = dependency.get().useCases

        assertEquals(
            expected = Outcome.Success(data = Unit),
            actual = useCases.seedUseCases.seedEntities(seed = Seed(tasks = listOf(FakeData.task, FakeData.task.copy(title = "duplicate"))))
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
            actual = useCases.seedUseCases.seedEntities(seed = Seed(registrations = listOf(sameUser, sameUsername)))
        )

        assertEquals(expected = FakeData.account, actual = useCases.accountUseCases.getAccount(userUuid = FakeData.user.uuid).successData().unstamped())
        assertEquals(expected = sameUsername.user, actual = useCases.userUseCases.getUser(uuid = sameUsername.user.uuid).successData().unstamped())
        assertEquals(expected = Outcome.NotFound, actual = useCases.accountUseCases.getAccount(userUuid = sameUsername.user.uuid))
    }

    /** Verifies that when the database fails, its writes report [Outcome.Error]. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val seedUseCases = dependency.get().useCases.seedUseCases
        database.get().reset()

        listOf(
            "seed" to seedUseCases.seed(),
            "seedSuperUser" to seedUseCases.seedSuperUser(uuid = uuid(), username = "su", password = "su_password_1"),
            "seedTranslations" to seedUseCases.seedTranslations(translations = FakeData.translations),
            "seedEntities" to seedUseCases.seedEntities(seed = seed)
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }

    /** Verifies that seeding a stored super user whose permissions cannot be restored reports [Outcome.Error]. */
    @Test
    fun seedSuperUserReportsAFailedPermissionRestore() = runServerTest {
        val useCases = dependency.get().useCases
        val seedUseCases = SeedGateway(
            database = database.get(),
            authenticationUseCases = useCases.authenticationUseCases,
            accountUseCases = object: AccountUseCases by useCases.accountUseCases {
                override suspend fun upsertAccount(account: Account, author: Author?): Outcome<Unit> = Outcome.Error
            }
        )

        assertEquals(expected = Outcome.Error, actual = seedUseCases.seedSuperUser(uuid = FakeData.user.uuid, username = FakeData.account.username, password = "su_password_1"))
        assertEquals(expected = FakeData.account.permissions, actual = useCases.accountUseCases.getAccount(userUuid = FakeData.user.uuid).successData().permissions)
    }
}
