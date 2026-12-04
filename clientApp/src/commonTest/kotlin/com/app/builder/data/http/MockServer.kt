package com.app.builder.data.http

import com.app.builder.domain.Building
import com.app.builder.domain.BuildingEquipment
import com.app.builder.domain.BuildingMaterial
import com.app.builder.domain.BuildingUser
import com.app.builder.domain.DeviceLocation
import com.app.builder.domain.Equipment
import com.app.builder.domain.EquipmentUser
import com.app.builder.domain.Material
import com.app.builder.domain.Registry
import com.app.builder.domain.Task
import com.app.builder.domain.TimePunch
import com.app.builder.domain.User
import com.app.builder.test.FakeData

/**
 * The rows the mock server answers on its collection routes, each stamped with the time of the request as its `receivedAt`.
 * Every collection holds the [FakeData] rows of its entity until a test replaces it.
 *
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
}
