package com.app.builder.data.http

import com.app.builder.domain.Account
import com.app.builder.domain.Authentication
import com.app.builder.domain.Building
import com.app.builder.domain.BuildingEquipment
import com.app.builder.domain.BuildingMaterial
import com.app.builder.domain.BuildingUser
import com.app.builder.domain.DeviceLocation
import com.app.builder.domain.Equipment
import com.app.builder.domain.EquipmentUser
import com.app.builder.domain.Material
import com.app.builder.domain.PushPayload
import com.app.builder.domain.Registry
import com.app.builder.domain.Task
import com.app.builder.domain.TimePunch
import com.app.builder.domain.Translation
import com.app.builder.domain.User
import com.app.builder.domain.UserCredentials
import com.app.builder.test.FakeData

/**
 * The data the mock server answers with.
 *
 * @property logins The authentication each pair of credentials logs in to. Refresh tokens and password changes are answered from it too.
 * @property accounts The accounts of [URL.Accounts], looked up by the uuid of their user.
 * @property translations The rows of [URL.Translations].
 * @property notification The payload [URL.Push] and [URL.Broadcast] send.
 * @property registries The rows of [URL.Registries].
 * @property users The rows of [URL.Users].
 * @property tasks The rows of [URL.Tasks].
 * @property deviceLocations The rows of [URL.DeviceLocations].
 * @property timePunches The rows of [URL.TimePunches].
 * @property buildings The rows of [URL.Buildings].
 * @property equipments The rows of [URL.Equipments].
 * @property buildingEquipments The rows of [URL.BuildingEquipments].
 * @property materials The rows of [URL.Materials].
 * @property buildingMaterials The rows of [URL.BuildingMaterials].
 * @property buildingUsers The rows of [URL.BuildingUsers].
 * @property equipmentUsers The rows of [URL.EquipmentUsers].
 */
class MockServer {
    var logins: Map<UserCredentials, Authentication> = mapOf(FakeData.adminCredentials to FakeData.adminAuthentication, FakeData.credentials to FakeData.authentication)
    var accounts: List<Account> = listOf(FakeData.adminAccount, FakeData.account)
    var translations: List<Translation> = FakeData.translations
    var notification: PushPayload = FakeData.notification

    var registries: List<Registry> = listOf(FakeData.registry)
    var users: List<User> = listOf(FakeData.adminUser, FakeData.user)
    var tasks: List<Task> = listOf(FakeData.task)
    var deviceLocations: List<DeviceLocation> = listOf(FakeData.deviceLocation)
    var timePunches: List<TimePunch> = listOf(FakeData.timePunch)
    var buildings: List<Building> = listOf(FakeData.building)
    var equipments: List<Equipment> = listOf(FakeData.equipment)
    var buildingEquipments: List<BuildingEquipment> = listOf(FakeData.buildingEquipment)
    var materials: List<Material> = listOf(FakeData.material)
    var buildingMaterials: List<BuildingMaterial> = listOf(FakeData.buildingMaterial)
    var buildingUsers: List<BuildingUser> = listOf(FakeData.buildingUser)
    var equipmentUsers: List<EquipmentUser> = listOf(FakeData.equipmentUser)

    /** Empties every collection, keeping the logins. */
    fun clear() {
        accounts = emptyList()
        translations = emptyList()
        registries = emptyList()
        users = emptyList()
        tasks = emptyList()
        deviceLocations = emptyList()
        timePunches = emptyList()
        buildings = emptyList()
        equipments = emptyList()
        buildingEquipments = emptyList()
        materials = emptyList()
        buildingMaterials = emptyList()
        buildingUsers = emptyList()
        equipmentUsers = emptyList()
    }
}
