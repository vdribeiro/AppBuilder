package com.app.builder.test

import com.app.builder.core.locale.now
import com.app.builder.core.platform.OS
import com.app.builder.core.security.toUuid
import com.app.builder.core.security.uuid
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.authentication.Authentication
import com.app.builder.domain.authentication.BearerToken
import com.app.builder.domain.authentication.RegistrationForm
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.building.Building
import com.app.builder.domain.buildingequipment.BuildingEquipment
import com.app.builder.domain.buildingmaterial.BuildingMaterial
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.material.Material
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.push.PushPayload
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.task.Task
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.translation.Translation
import com.app.builder.domain.user.User

/** A collection of fake data for testing. */
object FakeData {

    /** The application id the test suites run under, kept apart from the real app's. */
    const val APP_ID = "com.app.builder.test"

    /** The application name the test suites run under, which also names their data directory. */
    const val APP_NAME = "AppBuilder Test"

    /** The application version the test suites run under. */
    const val APP_VERSION = "0.0.0"

    val translations: List<Translation> = listOf(
        Translation(
            languageIso = "en",
            key = "key",
            value = "value"
        ),
        Translation(
            languageIso = "en",
            key = "hello_world",
            value = "Hello World!"
        ),
        Translation(
            languageIso = "pt",
            key = "chave",
            value = "valor"
        ),
    )

    val adminUser: User = User(
        uuid = "FFFFFFFF-FFFF-FFFF-FFFF-FFFFFFFFFFFF".toUuid()!!,
        name = "Admin",
        avatar = "The Last Airbender"
    )

    val user: User = User(
        name = "User"
    )

    val adminAccount: Account = Account(
        userUuid = adminUser.uuid,
        username = "admin",
        permissions = PermissionType.entries.associateWith { Permission.WRITE }
    )

    val account: Account = Account(
        userUuid = user.uuid,
        username = "user",
        permissions = PermissionType.entries.mapNotNull { type ->
            when (type) {
                PermissionType.CONFIG -> Permission.READ
                PermissionType.DESIGN -> Permission.READ
                PermissionType.REGISTRY -> null
                PermissionType.NOTIFICATION -> null
                PermissionType.TRANSLATION -> Permission.READ
                PermissionType.ACCOUNT -> Permission.READ
                PermissionType.USER -> Permission.READ
                PermissionType.DEVICE_LOCATION -> null
                PermissionType.NFC -> Permission.READ
                PermissionType.TASK -> Permission.READ
                PermissionType.TIME_PUNCH -> null
                PermissionType.FILE -> Permission.READ
                PermissionType.EQUIPMENT -> Permission.READ
                PermissionType.BUILDING -> Permission.READ
                PermissionType.BUILDING_EQUIPMENT -> Permission.READ
                PermissionType.MATERIAL -> Permission.READ
                PermissionType.BUILDING_MATERIAL -> Permission.READ
                PermissionType.BUILDING_USER -> Permission.READ
                PermissionType.EQUIPMENT_USER -> Permission.READ
            }?.let { type to it }
        }.toMap()
    )

    val adminBearerToken: BearerToken = BearerToken(
        accessToken = "adminAccessToken",
        refreshToken = "adminRefreshToken"
    )

    val bearerToken: BearerToken = BearerToken(
        accessToken = "accessToken",
        refreshToken = "refreshToken"
    )

    val expiredBearerToken: BearerToken = BearerToken(
        accessToken = "expiredAccessToken",
        refreshToken = "rejectedRefreshToken"
    )

    val adminCredentials = UserCredentials(
        username = adminAccount.username,
        password = "admin_password"
    )

    val credentials = UserCredentials(
        username = account.username,
        password = "user_password"
    )

    val adminRegistrationForm = RegistrationForm(
        user = adminUser,
        account = adminAccount,
        password = adminCredentials.password
    )

    val registrationForm = RegistrationForm(
        user = user,
        account = account,
        password = credentials.password
    )

    val adminAuthentication: Authentication = Authentication(
        user = adminUser,
        account = adminAccount,
        bearer = adminBearerToken
    )

    val authentication: Authentication = Authentication(
        user = user,
        account = account,
        bearer = bearerToken
    )

    val notification: PushPayload.Notification = PushPayload.Notification(
        userUuid = adminUser.uuid,
        title = "Notification Title",
        description = "Notification Description",
    )

    val entityNotification: PushPayload.EntityNotification = PushPayload.EntityNotification(
        userUuid = adminUser.uuid,
        title = "Entity Notification Title",
        description = "Entity Notification Description",
        entityType = EntityType.TRANSLATION
    )

    val adminEntityNotification: PushPayload.EntityNotification = entityNotification.copy(
        entityType = EntityType.NOTIFICATION,
        entityUuid = uuid()
    )

    val registry: Registry = Registry(
        requestUuid = uuid(),
        requestType = "POST",
        requestUtc = now(),
        requestSentUtc = now(),
        userUuid = adminUser.uuid,
        appVersion = "1.0.0",
        os = OS.Android,
        osVersion = "14",
        brand = "Google",
        model = "Pixel 8",
        deviceUuid = uuid(),
        entityUuid = user.uuid,
        entityType = EntityType.USER,
        payload = encode(value = user)
    )

    val task: Task = Task(
        title = "Task Title",
        description = "Task Description"
    )

    val timePunch: TimePunch = TimePunch(
        userUuid = user.uuid
    )

    val equipment: Equipment = Equipment(
        name = "Equipment Name",
        description = "Equipment Description"
    )

    val building: Building = Building(
        name = "Building Name",
        description = "Building Description",
        address = "Building Address",
        latitude = 41.1579,
        longitude = -8.6291
    )

    val buildingEquipment: BuildingEquipment = BuildingEquipment(
        buildingUuid = building.uuid,
        equipmentUuid = equipment.uuid
    )

    val material: Material = Material(
        name = "Material Name",
        description = "Material Description"
    )

    val buildingMaterial: BuildingMaterial = BuildingMaterial(
        buildingUuid = building.uuid,
        materialUuid = material.uuid,
        quantity = 3
    )

    val buildingUser: BuildingUser = BuildingUser(
        buildingUuid = building.uuid,
        userUuid = user.uuid
    )

    val equipmentUser: EquipmentUser = EquipmentUser(
        equipmentUuid = equipment.uuid,
        userUuid = user.uuid
    )

    val deviceLocation: DeviceLocation = DeviceLocation(
        uuid = uuid(),
        userUuid = user.uuid,
        provider = "gps",
        fixTime = now(),
        deviceTime = now(),
        latitude = 38.7223,
        longitude = -9.1393,
        altitude = 100.0,
        accuracy = 5.0,
        bearing = 90.0,
        speed = 1.5,
    )

    val registeredCode: RegisteredCode = RegisteredCode(
        identifier = "04A1B2C3D4E5F6",
        instruction = RegisteredCode.Instruction.OPEN,
        entityType = EntityType.BUILDING,
        entityUuid = building.uuid,
        latitude = 38.7223,
        longitude = -9.1393,
    )

    /**
     * Builds a registration form for a new user, based on [user] and [account] with a fresh UUID.
     *
     * @param username The login username of the new account.
     * @param permissions The permissions granted to the new account.
     * @return The [RegistrationForm] of the new user.
     */
    fun registrationForm(username: String, permissions: Map<PermissionType, Permission>): RegistrationForm {
        val newUser = user.copy(uuid = uuid())
        return RegistrationForm(
            user = newUser,
            account = account.copy(userUuid = newUser.uuid, username = username, permissions = permissions),
            password = credentials.password
        )
    }
}