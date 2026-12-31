package com.app.builder.domain.gateway

import com.app.builder.domain.gateway.account.AccountUseCases
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.building.BuildingUseCases
import com.app.builder.domain.gateway.buildingequipment.BuildingEquipmentUseCases
import com.app.builder.domain.gateway.buildingmaterial.BuildingMaterialUseCases
import com.app.builder.domain.gateway.buildinguser.BuildingUserUseCases
import com.app.builder.domain.gateway.config.ConfigUseCases
import com.app.builder.domain.gateway.devicelocation.DeviceLocationUseCases
import com.app.builder.domain.gateway.equipment.EquipmentUseCases
import com.app.builder.domain.gateway.equipmentuser.EquipmentUserUseCases
import com.app.builder.domain.gateway.file.FileUseCases
import com.app.builder.domain.gateway.job.JobUseCases
import com.app.builder.domain.gateway.material.MaterialUseCases
import com.app.builder.domain.gateway.push.PushUseCases
import com.app.builder.domain.gateway.registeredcode.RegisteredCodeUseCases
import com.app.builder.domain.gateway.registry.RegistryUseCases
import com.app.builder.domain.gateway.role.RoleUseCases
import com.app.builder.domain.gateway.status.StatusUseCases
import com.app.builder.domain.gateway.task.TaskUseCases
import com.app.builder.domain.gateway.timepunch.TimePunchUseCases
import com.app.builder.domain.gateway.translation.TranslationUseCases
import com.app.builder.domain.gateway.user.UserUseCases

/** A central interface that groups together all the use cases of the application. */
interface UseCases {
    /** The use cases for sending push notifications and for the notification preferences of the current user. */
    val pushUseCases: PushUseCases
    /** The use cases for managing feature flags and remote configs. */
    val configUseCases: ConfigUseCases
    /** The use cases for managing registries. */
    val registryUseCases: RegistryUseCases
    /** The use cases for authentication, registration, and session management. */
    val authenticationUseCases: AuthenticationUseCases
    /** The use cases for following the application status. */
    val statusUseCases: StatusUseCases
    /** The use cases for following the background jobs of the current user. */
    val jobUseCases: JobUseCases
    /** The use cases for managing users. */
    val userUseCases: UserUseCases
    /** The use cases for managing accounts. */
    val accountUseCases: AccountUseCases
    /** The use cases for managing roles. */
    val roleUseCases: RoleUseCases
    /** The use cases for managing tasks. */
    val taskUseCases: TaskUseCases
    /** The use cases for managing files. */
    val fileUseCases: FileUseCases
    /** The use cases for managing time punches. */
    val timePunchUseCases: TimePunchUseCases
    /** The use cases for managing device locations. */
    val deviceLocationUseCases: DeviceLocationUseCases
    /** The use cases for managing registered codes. */
    val registeredCodeUseCases: RegisteredCodeUseCases
    /** The use cases for managing equipments. */
    val equipmentUseCases: EquipmentUseCases
    /** The use cases for managing buildings. */
    val buildingUseCases: BuildingUseCases
    /** The use cases for managing building equipments. */
    val buildingEquipmentUseCases: BuildingEquipmentUseCases
    /** The use cases for managing materials. */
    val materialUseCases: MaterialUseCases
    /** The use cases for managing building materials. */
    val buildingMaterialUseCases: BuildingMaterialUseCases
    /** The use cases for managing building users. */
    val buildingUserUseCases: BuildingUserUseCases
    /** The use cases for managing equipment users. */
    val equipmentUserUseCases: EquipmentUserUseCases
    /** The use cases for browsing and editing translations. */
    val translationUseCases: TranslationUseCases
}
