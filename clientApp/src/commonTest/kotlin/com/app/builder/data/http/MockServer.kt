package com.app.builder.data.http

import com.app.builder.domain.Account
import com.app.builder.domain.Authentication
import com.app.builder.domain.Building
import com.app.builder.domain.BuildingEquipment
import com.app.builder.domain.BuildingMaterial
import com.app.builder.domain.BuildingUser
import com.app.builder.domain.DeviceLocation
import com.app.builder.domain.RegisteredCode
import com.app.builder.domain.Equipment
import com.app.builder.domain.EquipmentUser
import com.app.builder.domain.Material
import com.app.builder.domain.NotificationPreference
import com.app.builder.domain.PushPayload
import com.app.builder.domain.Registry
import com.app.builder.domain.Task
import com.app.builder.domain.TimePunch
import com.app.builder.domain.Translation
import com.app.builder.domain.User
import com.app.builder.domain.UserCredentials

/**
 * The data the mock server answers with.
 *
 * @property logins The authentication each pair of credentials logs in to. Refresh tokens and password changes are answered from it too.
 * @property accounts The rows of [URL.Accounts].
 * @property translations The rows of [URL.Translations].
 * @property notification The payload [URL.Push] and [URL.Broadcast] send.
 * @property registries The rows of [URL.Registries].
 * @property users The rows of [URL.Users].
 * @property tasks The rows of [URL.Tasks].
 * @property deviceLocations The rows of [URL.DeviceLocations].
 * @property registeredCodes The rows of [URL.RegisteredCodes].
 * @property timePunches The rows of [URL.TimePunches].
 * @property buildings The rows of [URL.Buildings].
 * @property equipments The rows of [URL.Equipments].
 * @property buildingEquipments The rows of [URL.BuildingEquipments].
 * @property materials The rows of [URL.Materials].
 * @property buildingMaterials The rows of [URL.BuildingMaterials].
 * @property buildingUsers The rows of [URL.BuildingUsers].
 * @property equipmentUsers The rows of [URL.EquipmentUsers].
 * @property notificationPreferences The rows of [URL.NotificationPreferences].
 */
class MockServer {
    var logins: Map<UserCredentials, Authentication> = emptyMap()
    var accounts: List<Account> = emptyList()
    var translations: List<Translation> = emptyList()
    var notification: PushPayload? = null

    var registries: List<Registry> = emptyList()
    var users: List<User> = emptyList()
    var tasks: List<Task> = emptyList()
    var deviceLocations: List<DeviceLocation> = emptyList()
    var registeredCodes: List<RegisteredCode> = emptyList()
    var timePunches: List<TimePunch> = emptyList()
    var buildings: List<Building> = emptyList()
    var equipments: List<Equipment> = emptyList()
    var buildingEquipments: List<BuildingEquipment> = emptyList()
    var materials: List<Material> = emptyList()
    var buildingMaterials: List<BuildingMaterial> = emptyList()
    var buildingUsers: List<BuildingUser> = emptyList()
    var equipmentUsers: List<EquipmentUser> = emptyList()
    var notificationPreferences: List<NotificationPreference> = emptyList()
}
