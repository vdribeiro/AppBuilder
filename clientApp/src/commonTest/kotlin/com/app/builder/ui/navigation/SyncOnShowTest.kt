package com.app.builder.ui.navigation

import kotlin.test.Test
import kotlin.test.assertEquals
import app.cash.sqldelight.async.coroutines.awaitAsList
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.EntityType
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.scheduler.Job
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.building.BuildingListScreenAction
import com.app.builder.ui.navigation.building.BuildingListScreenState
import com.app.builder.ui.navigation.building.BuildingListScreenStore
import com.app.builder.ui.navigation.configs.ConfigsScreenAction
import com.app.builder.ui.navigation.configs.ConfigsScreenState
import com.app.builder.ui.navigation.configs.ConfigsScreenStore
import com.app.builder.ui.navigation.devicelocation.DeviceLocationListScreenAction
import com.app.builder.ui.navigation.devicelocation.DeviceLocationListScreenState
import com.app.builder.ui.navigation.devicelocation.DeviceLocationListScreenStore
import com.app.builder.ui.navigation.equipment.EquipmentListScreenAction
import com.app.builder.ui.navigation.equipment.EquipmentListScreenState
import com.app.builder.ui.navigation.equipment.EquipmentListScreenStore
import com.app.builder.ui.navigation.file.FileListScreenAction
import com.app.builder.ui.navigation.file.FileListScreenState
import com.app.builder.ui.navigation.file.FileListScreenStore
import com.app.builder.ui.navigation.material.MaterialListScreenAction
import com.app.builder.ui.navigation.material.MaterialListScreenState
import com.app.builder.ui.navigation.material.MaterialListScreenStore
import com.app.builder.ui.navigation.nfc.NfcScreenAction
import com.app.builder.ui.navigation.nfc.NfcScreenState
import com.app.builder.ui.navigation.nfc.NfcScreenStore
import com.app.builder.ui.navigation.registry.RegistryListScreenAction
import com.app.builder.ui.navigation.registry.RegistryListScreenState
import com.app.builder.ui.navigation.registry.RegistryListScreenStore
import com.app.builder.ui.navigation.task.TaskListScreenAction
import com.app.builder.ui.navigation.task.TaskListScreenState
import com.app.builder.ui.navigation.task.TaskListScreenStore
import com.app.builder.ui.navigation.timepunch.TimePunchListScreenAction
import com.app.builder.ui.navigation.timepunch.TimePunchListScreenState
import com.app.builder.ui.navigation.timepunch.TimePunchListScreenStore
import com.app.builder.ui.navigation.translations.TranslationsScreenAction
import com.app.builder.ui.navigation.translations.TranslationsScreenState
import com.app.builder.ui.navigation.translations.TranslationsScreenStore
import com.app.builder.ui.navigation.user.UserListScreenAction
import com.app.builder.ui.navigation.user.UserListScreenState
import com.app.builder.ui.navigation.user.UserListScreenStore

class SyncOnShowTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /**
     * A screen that syncs when shown.
     *
     * @property name The name of the screen, used in assertion messages.
     * @property entityTypes The entity types the screen syncs.
     * @property sync Creates the screen's store and sends its sync action.
     */
    private class SyncingScreen(
        val name: String,
        val entityTypes: Set<EntityType>,
        val sync: SyncOnShowTest.(UseCases) -> Unit,
    )

    /** Every screen that syncs when shown. */
    private val screens = listOf(
        SyncingScreen(name = "User", entityTypes = setOf(EntityType.USER, EntityType.ACCOUNT, EntityType.ROLE, EntityType.BUILDING_USER, EntityType.EQUIPMENT_USER)) { useCases ->
            store {
                UserListScreenStore(
                    state = UserListScreenState(),
                    router = router,
                    userUseCases = useCases.userUseCases,
                    accountUseCases = useCases.accountUseCases,
                    roleUseCases = useCases.roleUseCases,
                    buildingUserUseCases = useCases.buildingUserUseCases,
                    equipmentUserUseCases = useCases.equipmentUserUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
                .send(action = UserListScreenAction.SyncUsers)
        },
        SyncingScreen(name = "Building", entityTypes = setOf(EntityType.BUILDING, EntityType.BUILDING_EQUIPMENT, EntityType.BUILDING_MATERIAL, EntityType.BUILDING_USER)) { useCases ->
            store {
                BuildingListScreenStore(
                    state = BuildingListScreenState(),
                    router = router,
                    buildingUseCases = useCases.buildingUseCases,
                    buildingEquipmentUseCases = useCases.buildingEquipmentUseCases,
                    buildingMaterialUseCases = useCases.buildingMaterialUseCases,
                    buildingUserUseCases = useCases.buildingUserUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
                .send(action = BuildingListScreenAction.SyncBuildings)
        },
        SyncingScreen(name = "Equipment", entityTypes = setOf(EntityType.EQUIPMENT, EntityType.BUILDING_EQUIPMENT, EntityType.EQUIPMENT_USER)) { useCases ->
            store {
                EquipmentListScreenStore(
                    state = EquipmentListScreenState(),
                    router = router,
                    equipmentUseCases = useCases.equipmentUseCases,
                    buildingEquipmentUseCases = useCases.buildingEquipmentUseCases,
                    equipmentUserUseCases = useCases.equipmentUserUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
                .send(action = EquipmentListScreenAction.SyncEquipments)
        },
        SyncingScreen(name = "Material", entityTypes = setOf(EntityType.MATERIAL, EntityType.BUILDING_MATERIAL)) { useCases ->
            store { MaterialListScreenStore(state = MaterialListScreenState(), router = router, materialUseCases = useCases.materialUseCases, buildingMaterialUseCases = useCases.buildingMaterialUseCases) }
                .send(action = MaterialListScreenAction.SyncMaterials)
        },
        SyncingScreen(name = "Task", entityTypes = setOf(EntityType.TASK)) { useCases ->
            store { TaskListScreenStore(state = TaskListScreenState(), router = router, taskUseCases = useCases.taskUseCases, userUseCases = useCases.userUseCases, authenticationUseCases = useCases.authenticationUseCases) }
                .send(action = TaskListScreenAction.SyncTasks)
        },
        SyncingScreen(name = "File", entityTypes = setOf(EntityType.FILE)) { useCases ->
            store { FileListScreenStore(state = FileListScreenState(), router = router, fileUseCases = useCases.fileUseCases, userUseCases = useCases.userUseCases, authenticationUseCases = useCases.authenticationUseCases) }
                .send(action = FileListScreenAction.SyncFiles)
        },
        SyncingScreen(name = "TimePunch", entityTypes = setOf(EntityType.TIME_PUNCH)) { useCases ->
            store {
                TimePunchListScreenStore(
                    state = TimePunchListScreenState(),
                    router = router,
                    timePunchUseCases = useCases.timePunchUseCases,
                    deviceLocationUseCases = useCases.deviceLocationUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
                .send(action = TimePunchListScreenAction.SyncTimePunches)
        },
        SyncingScreen(name = "DeviceLocation", entityTypes = setOf(EntityType.DEVICE_LOCATION)) { useCases ->
            store {
                DeviceLocationListScreenStore(
                    state = DeviceLocationListScreenState(),
                    router = router,
                    deviceLocationUseCases = useCases.deviceLocationUseCases,
                    userUseCases = useCases.userUseCases,
                    authenticationUseCases = useCases.authenticationUseCases
                )
            }
                .send(action = DeviceLocationListScreenAction.SyncDeviceLocations)
        },
        SyncingScreen(name = "Registry", entityTypes = setOf(EntityType.REGISTRY)) { useCases ->
            store { RegistryListScreenStore(state = RegistryListScreenState(), router = router, registryUseCases = useCases.registryUseCases, authenticationUseCases = useCases.authenticationUseCases) }
                .send(action = RegistryListScreenAction.SyncRegistries)
        },
        SyncingScreen(name = "Nfc", entityTypes = setOf(EntityType.REGISTERED_CODE)) { useCases ->
            store { NfcScreenStore(state = NfcScreenState(), authenticationUseCases = useCases.authenticationUseCases, accountUseCases = useCases.accountUseCases, registeredCodeUseCases = useCases.registeredCodeUseCases) }
                .send(action = NfcScreenAction.SyncRegisteredCodes)
        },
        SyncingScreen(name = "Translations", entityTypes = setOf(EntityType.TRANSLATION)) { useCases ->
            store { TranslationsScreenStore(state = TranslationsScreenState(), translationUseCases = useCases.translationUseCases, authenticationUseCases = useCases.authenticationUseCases) }
                .send(action = TranslationsScreenAction.SyncTranslations)
        },
        SyncingScreen(name = "Configs", entityTypes = setOf(EntityType.CLIENT_FLAG, EntityType.CLIENT_CONFIG, EntityType.SERVER_FLAG, EntityType.SERVER_CONFIG)) { useCases ->
            store { ConfigsScreenStore(state = ConfigsScreenState(), configUseCases = useCases.configUseCases, authenticationUseCases = useCases.authenticationUseCases) }
                .send(action = ConfigsScreenAction.Sync)
        },
    )

    /**
     * Logs an admin in.
     *
     * @return The admin's use cases.
     */
    private suspend fun loginAdmin(): UseCases {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        return useCases
    }

    /**
     * Gets the entity types of the collection sync jobs queued so far.
     *
     * @return The entity types of the GET jobs without an entity, in any state.
     */
    private suspend fun syncedEntityTypes(): Set<EntityType> =
        dependency.get().database.jobQueries.getJobsByState(states = Job.State.entries).awaitAsList()
            .filter { it.type == Job.Type.GET && it.entityUuid == null }
            .map { it.entityType }
            .toSet()

    /** Verifies that each screen's sync action queues a collection sync of every entity type it shows, and of no other, while the syncOnShow flag is on. */
    @Test
    fun syncActionQueuesTheScreensSyncs() = runUnitTest {
        ClientFlags.set { it.copy(syncOnShow = true) }
        val useCases = loginAdmin()

        screens.forEach { screen ->
            dependency.get().database.jobQueries.deleteJobsByState(states = Job.State.entries)
            screen.sync(this@SyncOnShowTest, useCases)
            testScheduler.advanceUntilIdle()

            assertEquals(expected = screen.entityTypes, actual = syncedEntityTypes(), message = screen.name)
        }
    }

    /** Verifies that no screen's sync action queues a sync while the syncOnShow flag is off. */
    @Test
    fun syncActionQueuesNothingWhileTheFlagIsOff() = runUnitTest {
        val useCases = loginAdmin()

        screens.forEach { screen ->
            screen.sync(this@SyncOnShowTest, useCases)
            testScheduler.advanceUntilIdle()

            assertEquals(expected = emptySet(), actual = syncedEntityTypes(), message = screen.name)
        }
    }
}
