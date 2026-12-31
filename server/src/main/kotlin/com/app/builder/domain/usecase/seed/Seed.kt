package com.app.builder.domain.usecase.seed

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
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
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.task.Task
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.user.User

/**
 * The content of a seed file.
 *
 * @property referenceTime The latest time of the file, or `null` when its times are not moved on seeding.
 * @property users The users without an account.
 * @property registrations The users with an account, each with the account and its login password.
 * @property tasks The tasks.
 * @property files The files, without their content.
 * @property timePunches The time punches.
 * @property deviceLocations The device location fixes.
 * @property equipments The equipments.
 * @property buildings The buildings.
 * @property materials The materials.
 * @property buildingEquipments The links between buildings and equipments.
 * @property buildingMaterials The links between buildings and materials.
 * @property buildingUsers The links between buildings and users.
 * @property equipmentUsers The links between equipments and users.
 * @property registries The registry entries.
 * @property registeredCodes The registered codes.
 * @property notificationPreferences The notification choices of each user, by the UUID of the user.
 */
@Serializable
data class Seed(
    val referenceTime: Instant? = null,
    val users: List<User> = emptyList(),
    val registrations: List<RegistrationForm> = emptyList(),
    val tasks: List<Task> = emptyList(),
    val files: List<FileMetadata> = emptyList(),
    val timePunches: List<TimePunch> = emptyList(),
    val deviceLocations: List<DeviceLocation> = emptyList(),
    val equipments: List<Equipment> = emptyList(),
    val buildings: List<Building> = emptyList(),
    val materials: List<Material> = emptyList(),
    val buildingEquipments: List<BuildingEquipment> = emptyList(),
    val buildingMaterials: List<BuildingMaterial> = emptyList(),
    val buildingUsers: List<BuildingUser> = emptyList(),
    val equipmentUsers: List<EquipmentUser> = emptyList(),
    val registries: List<Registry> = emptyList(),
    val registeredCodes: List<RegisteredCode> = emptyList(),
    val notificationPreferences: Map<Uuid, List<NotificationPreference>> = emptyMap()
)
