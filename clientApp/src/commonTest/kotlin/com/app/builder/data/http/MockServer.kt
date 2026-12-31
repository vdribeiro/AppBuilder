package com.app.builder.data.http

import kotlin.uuid.Uuid
import com.app.builder.domain.account.Account
import com.app.builder.domain.authentication.Authentication
import com.app.builder.domain.authentication.UserCredentials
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
import com.app.builder.domain.push.PushPayload
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.role.Role
import com.app.builder.domain.task.Task
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.translation.Translation
import com.app.builder.domain.user.User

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
 * @property files The rows of [URL.Files].
 * @property fileContents The content of the files, by the UUID of the file. An upload adds to it.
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
 * @property roles The rows of [URL.Roles].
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
    var files: List<FileMetadata> = emptyList()
    var fileContents: Map<Uuid, ByteArray> = emptyMap()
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
    var roles: List<Role> = emptyList()
    var notificationPreferences: List<NotificationPreference> = emptyList()
}
