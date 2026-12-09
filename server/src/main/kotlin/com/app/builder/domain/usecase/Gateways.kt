package com.app.builder.domain.usecase

import org.jetbrains.exposed.v1.r2dbc.R2dbcDatabase
import com.app.builder.data.signal.InstanceSignal
import com.app.builder.domain.file.FileStorage
import com.app.builder.domain.usecase.account.AccountGateway
import com.app.builder.domain.usecase.account.AccountUseCases
import com.app.builder.domain.usecase.authentication.AuthenticationGateway
import com.app.builder.domain.usecase.authentication.AuthenticationUseCases
import com.app.builder.domain.usecase.building.BuildingGateway
import com.app.builder.domain.usecase.building.BuildingUseCases
import com.app.builder.domain.usecase.buildingequipment.BuildingEquipmentGateway
import com.app.builder.domain.usecase.buildingequipment.BuildingEquipmentUseCases
import com.app.builder.domain.usecase.buildingmaterial.BuildingMaterialGateway
import com.app.builder.domain.usecase.buildingmaterial.BuildingMaterialUseCases
import com.app.builder.domain.usecase.buildinguser.BuildingUserGateway
import com.app.builder.domain.usecase.buildinguser.BuildingUserUseCases
import com.app.builder.domain.usecase.config.ConfigGateway
import com.app.builder.domain.usecase.config.ConfigUseCases
import com.app.builder.domain.usecase.connection.ConnectionGateway
import com.app.builder.domain.usecase.connection.ConnectionUseCases
import com.app.builder.domain.usecase.devicelocation.DeviceLocationGateway
import com.app.builder.domain.usecase.devicelocation.DeviceLocationUseCases
import com.app.builder.domain.usecase.devicetoken.DeviceTokenGateway
import com.app.builder.domain.usecase.devicetoken.DeviceTokenUseCases
import com.app.builder.domain.usecase.equipment.EquipmentGateway
import com.app.builder.domain.usecase.equipment.EquipmentUseCases
import com.app.builder.domain.usecase.equipmentuser.EquipmentUserGateway
import com.app.builder.domain.usecase.equipmentuser.EquipmentUserUseCases
import com.app.builder.domain.usecase.file.FileGateway
import com.app.builder.domain.usecase.file.FileUseCases
import com.app.builder.domain.usecase.material.MaterialGateway
import com.app.builder.domain.usecase.material.MaterialUseCases
import com.app.builder.domain.usecase.notification.NotificationsGateway
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryGateway
import com.app.builder.domain.usecase.registry.RegistryUseCases
import com.app.builder.domain.usecase.seed.SeedGateway
import com.app.builder.domain.usecase.seed.SeedUseCases
import com.app.builder.domain.usecase.task.TaskGateway
import com.app.builder.domain.usecase.task.TaskUseCases
import com.app.builder.domain.usecase.ticket.TicketGateway
import com.app.builder.domain.usecase.ticket.TicketUseCases
import com.app.builder.domain.usecase.timepunch.TimePunchGateway
import com.app.builder.domain.usecase.timepunch.TimePunchUseCases
import com.app.builder.domain.usecase.tombstone.TombstoneGateway
import com.app.builder.domain.usecase.tombstone.TombstoneUseCases
import com.app.builder.domain.usecase.translation.TranslationGateway
import com.app.builder.domain.usecase.translation.TranslationUseCases
import com.app.builder.domain.usecase.user.UserGateway
import com.app.builder.domain.usecase.user.UserUseCases

/**
 * Composes the concrete gateway implementation of every [UseCases] property, wiring each one to the shared [database] and, where needed, [instanceSignal].
 *
 * @param database The reactive database instance shared by every gateway.
 * @param instanceSignal The pub/sub bus shared by gateways that need to signal across server instances.
 * @param fileStorage The storage holding the content of files.
 */
class Gateways(
    database: R2dbcDatabase,
    instanceSignal: InstanceSignal,
    fileStorage: FileStorage
): UseCases {
    override val configUseCases: ConfigUseCases = ConfigGateway(database = database, instanceSignal = instanceSignal)
    override val translationUseCases: TranslationUseCases = TranslationGateway(database = database)
    override val notificationsUseCases: NotificationsUseCases = NotificationsGateway(database = database, instanceSignal = instanceSignal)
    override val authenticationUseCases: AuthenticationUseCases = AuthenticationGateway(database = database, notificationsUseCases = notificationsUseCases)
    override val registryUseCases: RegistryUseCases = RegistryGateway(database = database)
    override val deviceTokenUseCases: DeviceTokenUseCases = DeviceTokenGateway(database = database)
    override val ticketUseCases: TicketUseCases = TicketGateway(database = database)
    override val connectionUseCases: ConnectionUseCases = ConnectionGateway(database = database)
    override val userUseCases: UserUseCases = UserGateway(database = database)
    override val accountUseCases: AccountUseCases = AccountGateway(database = database, notificationsUseCases = notificationsUseCases)
    override val seedUseCases: SeedUseCases = SeedGateway(database = database, authenticationUseCases = authenticationUseCases, accountUseCases = accountUseCases)
    override val tombstoneUseCases: TombstoneUseCases = TombstoneGateway(database = database)
    override val deviceLocationUseCases: DeviceLocationUseCases = DeviceLocationGateway(database = database, notificationsUseCases = notificationsUseCases)
    override val taskUseCases: TaskUseCases = TaskGateway(database = database, notificationsUseCases = notificationsUseCases)
    override val timePunchUseCases: TimePunchUseCases = TimePunchGateway(database = database, notificationsUseCases = notificationsUseCases)
    override val fileUseCases: FileUseCases = FileGateway(database = database, fileStorage = fileStorage)
    override val equipmentUseCases: EquipmentUseCases = EquipmentGateway(database = database, notificationsUseCases = notificationsUseCases)
    override val buildingUseCases: BuildingUseCases = BuildingGateway(database = database, notificationsUseCases = notificationsUseCases)
    override val buildingEquipmentUseCases: BuildingEquipmentUseCases = BuildingEquipmentGateway(database = database, notificationsUseCases = notificationsUseCases)
    override val materialUseCases: MaterialUseCases = MaterialGateway(database = database, notificationsUseCases = notificationsUseCases)
    override val buildingMaterialUseCases: BuildingMaterialUseCases = BuildingMaterialGateway(database = database, notificationsUseCases = notificationsUseCases)
    override val buildingUserUseCases: BuildingUserUseCases = BuildingUserGateway(database = database, notificationsUseCases = notificationsUseCases)
    override val equipmentUserUseCases: EquipmentUserUseCases = EquipmentUserGateway(database = database, notificationsUseCases = notificationsUseCases)
}
