package com.app.builder.domain.gateway

import kotlinx.coroutines.flow.StateFlow
import io.ktor.client.HttpClient
import com.app.builder.domain.account.Account
import com.app.builder.domain.clock.ClockService
import com.app.builder.domain.gateway.account.AccountGateway
import com.app.builder.domain.gateway.account.AccountRepository
import com.app.builder.domain.gateway.account.AccountUseCases
import com.app.builder.domain.gateway.authentication.AuthenticationGateway
import com.app.builder.domain.gateway.authentication.AuthenticationRepository
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.building.BuildingGateway
import com.app.builder.domain.gateway.building.BuildingRepository
import com.app.builder.domain.gateway.building.BuildingUseCases
import com.app.builder.domain.gateway.buildingequipment.BuildingEquipmentGateway
import com.app.builder.domain.gateway.buildingequipment.BuildingEquipmentRepository
import com.app.builder.domain.gateway.buildingequipment.BuildingEquipmentUseCases
import com.app.builder.domain.gateway.buildingmaterial.BuildingMaterialGateway
import com.app.builder.domain.gateway.buildingmaterial.BuildingMaterialRepository
import com.app.builder.domain.gateway.buildingmaterial.BuildingMaterialUseCases
import com.app.builder.domain.gateway.buildinguser.BuildingUserGateway
import com.app.builder.domain.gateway.buildinguser.BuildingUserRepository
import com.app.builder.domain.gateway.buildinguser.BuildingUserUseCases
import com.app.builder.domain.gateway.config.ConfigGateway
import com.app.builder.domain.gateway.config.ConfigRepository
import com.app.builder.domain.gateway.config.ConfigUseCases
import com.app.builder.domain.gateway.devicelocation.DeviceLocationGateway
import com.app.builder.domain.gateway.devicelocation.DeviceLocationRepository
import com.app.builder.domain.gateway.devicelocation.DeviceLocationUseCases
import com.app.builder.domain.gateway.equipment.EquipmentGateway
import com.app.builder.domain.gateway.equipment.EquipmentRepository
import com.app.builder.domain.gateway.equipment.EquipmentUseCases
import com.app.builder.domain.gateway.equipmentuser.EquipmentUserGateway
import com.app.builder.domain.gateway.equipmentuser.EquipmentUserRepository
import com.app.builder.domain.gateway.equipmentuser.EquipmentUserUseCases
import com.app.builder.domain.gateway.file.FileGateway
import com.app.builder.domain.gateway.file.FileRepository
import com.app.builder.domain.gateway.file.FileUseCases
import com.app.builder.domain.gateway.job.JobGateway
import com.app.builder.domain.gateway.job.JobUseCases
import com.app.builder.domain.gateway.material.MaterialGateway
import com.app.builder.domain.gateway.material.MaterialRepository
import com.app.builder.domain.gateway.material.MaterialUseCases
import com.app.builder.domain.gateway.push.PushGateway
import com.app.builder.domain.gateway.push.PushRepository
import com.app.builder.domain.gateway.push.PushUseCases
import com.app.builder.domain.gateway.registeredcode.RegisteredCodeGateway
import com.app.builder.domain.gateway.registeredcode.RegisteredCodeRepository
import com.app.builder.domain.gateway.registeredcode.RegisteredCodeUseCases
import com.app.builder.domain.gateway.registry.RegistryGateway
import com.app.builder.domain.gateway.registry.RegistryRepository
import com.app.builder.domain.gateway.registry.RegistryUseCases
import com.app.builder.domain.gateway.role.RoleGateway
import com.app.builder.domain.gateway.role.RoleRepository
import com.app.builder.domain.gateway.role.RoleUseCases
import com.app.builder.domain.gateway.status.StatusGateway
import com.app.builder.domain.gateway.status.StatusUseCases
import com.app.builder.domain.gateway.task.TaskGateway
import com.app.builder.domain.gateway.task.TaskRepository
import com.app.builder.domain.gateway.task.TaskUseCases
import com.app.builder.domain.gateway.timepunch.TimePunchGateway
import com.app.builder.domain.gateway.timepunch.TimePunchRepository
import com.app.builder.domain.gateway.timepunch.TimePunchUseCases
import com.app.builder.domain.gateway.translation.TranslationGateway
import com.app.builder.domain.gateway.translation.TranslationRepository
import com.app.builder.domain.gateway.translation.TranslationUseCases
import com.app.builder.domain.gateway.user.UserGateway
import com.app.builder.domain.gateway.user.UserRepository
import com.app.builder.domain.gateway.user.UserUseCases
import com.app.builder.domain.scheduler.Scheduler
import database.AppDatabase

/**
 * Gateways.
 *
 * @param currentAccount The account of the user tied with the gateways, holding its latest permissions.
 * @param database The SQLite database instance.
 * @param plainHttpClient The HTTP client without bearer token handling.
 * @param httpClient The HTTP client with bearer token handling.
 * @param scheduler The job scheduler for background tasks.
 * @param clockService The service managing the device's clock.
 */
class Gateways(
    currentAccount: StateFlow<Account>,
    database: AppDatabase,
    plainHttpClient: HttpClient,
    httpClient: HttpClient,
    scheduler: Scheduler,
    clockService: ClockService
): UseCases, Repositories {

    private val translationGateway: TranslationGateway = TranslationGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val translationUseCases: TranslationUseCases = translationGateway
    override val translationRepository: TranslationRepository = translationGateway

    private val pushGateway: PushGateway = PushGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val pushUseCases: PushUseCases = pushGateway
    override val pushRepository: PushRepository = pushGateway

    private val deviceLocationGateway: DeviceLocationGateway = DeviceLocationGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val deviceLocationUseCases: DeviceLocationUseCases = deviceLocationGateway
    override val deviceLocationRepository: DeviceLocationRepository = deviceLocationGateway

    private val registeredCodeGateway: RegisteredCodeGateway = RegisteredCodeGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val registeredCodeUseCases: RegisteredCodeUseCases = registeredCodeGateway
    override val registeredCodeRepository: RegisteredCodeRepository = registeredCodeGateway

    private val configGateway: ConfigGateway = ConfigGateway(
        currentAccount = currentAccount,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val configUseCases: ConfigUseCases = configGateway
    override val configRepository: ConfigRepository = configGateway

    private val registryGateway: RegistryGateway = RegistryGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val registryUseCases: RegistryUseCases = registryGateway
    override val registryRepository: RegistryRepository = registryGateway

    private val authenticationGateway: AuthenticationGateway = AuthenticationGateway(
        database = database,
        httpClient = plainHttpClient,
        scheduler = scheduler,
        registeredCodeRepository = registeredCodeRepository
    )
    override val authenticationUseCases: AuthenticationUseCases = authenticationGateway
    override val authenticationRepository: AuthenticationRepository = authenticationGateway

    private val statusGateway: StatusGateway = StatusGateway(
        scheduler = scheduler,
        clockService = clockService
    )
    override val statusUseCases: StatusUseCases = statusGateway

    private val jobGateway: JobGateway = JobGateway(
        currentAccount = currentAccount,
        scheduler = scheduler
    )
    override val jobUseCases: JobUseCases = jobGateway

    private val userGateway: UserGateway = UserGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val userUseCases: UserUseCases = userGateway
    override val userRepository: UserRepository = userGateway

    private val accountGateway: AccountGateway = AccountGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val accountUseCases: AccountUseCases = accountGateway
    override val accountRepository: AccountRepository = accountGateway

    private val roleGateway: RoleGateway = RoleGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val roleUseCases: RoleUseCases = roleGateway
    override val roleRepository: RoleRepository = roleGateway

    private val taskGateway: TaskGateway = TaskGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val taskUseCases: TaskUseCases = taskGateway
    override val taskRepository: TaskRepository = taskGateway

    private val fileGateway: FileGateway = FileGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val fileUseCases: FileUseCases = fileGateway
    override val fileRepository: FileRepository = fileGateway

    private val timePunchGateway: TimePunchGateway = TimePunchGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val timePunchUseCases: TimePunchUseCases = timePunchGateway
    override val timePunchRepository: TimePunchRepository = timePunchGateway

    private val equipmentGateway: EquipmentGateway = EquipmentGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val equipmentUseCases: EquipmentUseCases = equipmentGateway
    override val equipmentRepository: EquipmentRepository = equipmentGateway

    private val buildingGateway: BuildingGateway = BuildingGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val buildingUseCases: BuildingUseCases = buildingGateway
    override val buildingRepository: BuildingRepository = buildingGateway

    private val buildingEquipmentGateway: BuildingEquipmentGateway = BuildingEquipmentGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val buildingEquipmentUseCases: BuildingEquipmentUseCases = buildingEquipmentGateway
    override val buildingEquipmentRepository: BuildingEquipmentRepository = buildingEquipmentGateway

    private val materialGateway: MaterialGateway = MaterialGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val materialUseCases: MaterialUseCases = materialGateway
    override val materialRepository: MaterialRepository = materialGateway

    private val buildingMaterialGateway: BuildingMaterialGateway = BuildingMaterialGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val buildingMaterialUseCases: BuildingMaterialUseCases = buildingMaterialGateway
    override val buildingMaterialRepository: BuildingMaterialRepository = buildingMaterialGateway

    private val buildingUserGateway: BuildingUserGateway = BuildingUserGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val buildingUserUseCases: BuildingUserUseCases = buildingUserGateway
    override val buildingUserRepository: BuildingUserRepository = buildingUserGateway

    private val equipmentUserGateway: EquipmentUserGateway = EquipmentUserGateway(
        currentAccount = currentAccount,
        database = database,
        httpClient = httpClient,
        scheduler = scheduler
    )
    override val equipmentUserUseCases: EquipmentUserUseCases = equipmentUserGateway
    override val equipmentUserRepository: EquipmentUserRepository = equipmentUserGateway
}
