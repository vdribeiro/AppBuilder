package com.app.builder.ui.navigation.dashboard

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.minutes
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.gateway.UseCases
import com.app.builder.domain.task.Task
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.navigation.Screen

class DashboardScreenStoreTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, dashboard = true, timePunches = true, tasks = true, equipments = true, equipmentUsers = true, jobs = true) }
    }

    /**
     * Logs the admin user in.
     *
     * @return The use cases of the admin user.
     */
    private suspend fun login(): UseCases {
        val useCases = dependency.get().getUserDependency(account = FakeData.adminAccount).useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        return useCases
    }

    /**
     * Creates the dashboard store of the user of [useCases].
     *
     * @param useCases The use cases of the user.
     * @return The [DashboardScreenStore].
     */
    private fun dashboardStore(useCases: UseCases): DashboardScreenStore = store {
        DashboardScreenStore(
            state = DashboardScreenState(),
            router = router,
            authenticationUseCases = useCases.authenticationUseCases,
            timePunchUseCases = useCases.timePunchUseCases,
            taskUseCases = useCases.taskUseCases,
            equipmentUserUseCases = useCases.equipmentUserUseCases,
            jobUseCases = useCases.jobUseCases,
        )
    }

    /** Verifies that the time section counts the ended shifts of the last day and week, and tells since when the shift in progress started. */
    @Test
    fun timeCountsEndedShiftsAndTheShiftInProgress() = runUnitTest {
        val useCases = login()
        val now = now()
        val clockedIn = now - 30.minutes
        listOf(now - 3.hours, now - 1.hours, clockedIn).forEach {
            useCases.timePunchUseCases.upsertTimePunch(timePunch = TimePunch(userUuid = FakeData.adminUser.uuid, time = it))
        }
        useCases.timePunchUseCases.upsertTimePunch(timePunch = TimePunch(userUuid = uuid(), time = now - 2.hours))

        val time = dashboardStore(useCases = useCases).stateFlow.first { it.time?.clockedInSince != null }.time

        assertEquals(expected = clockedIn, actual = time?.clockedInSince)
        assertEquals(expected = 2.hours, actual = time?.day)
        assertEquals(expected = 2.hours, actual = time?.week)
    }

    /** Verifies that the tasks section lists only the current user's tasks to do that are not deleted, and the equipments section the equipments linked to the current user. */
    @Test
    fun listsMyTasksToDoAndMyEquipments() = runUnitTest {
        val useCases = login()
        val mine = Task(title = "Mine", userUuid = FakeData.adminUser.uuid)
        listOf(
            mine,
            Task(title = "Complete", state = Task.State.COMPLETE, userUuid = FakeData.adminUser.uuid),
            Task(title = "Deleted", deletedAt = now(), userUuid = FakeData.adminUser.uuid),
            Task(title = "Other", userUuid = uuid()),
        ).forEach { useCases.taskUseCases.upsertTask(task = it) }
        val linked = Equipment(name = "Linked")
        listOf(linked, Equipment(name = "Unlinked")).forEach { useCases.equipmentUseCases.upsertEquipment(equipment = it) }
        useCases.equipmentUserUseCases.upsertEquipmentUser(equipmentUser = EquipmentUser(equipmentUuid = linked.uuid, userUuid = FakeData.adminUser.uuid))

        val state = dashboardStore(useCases = useCases).stateFlow.first { it.tasks?.isNotEmpty() == true && it.equipments?.isNotEmpty() == true }

        assertEquals(expected = listOf(mine.uuid), actual = state.tasks?.map { it.task.uuid })
        assertEquals(expected = listOf(linked.uuid), actual = state.equipments?.map { it.equipment.uuid })
    }

    /** Verifies that a section is hidden while its client flag is off, while a section whose flag is on shows. */
    @Test
    fun sectionsHiddenWhileTheirFlagsAreOff() = runUnitTest {
        ClientFlags.set { it.copy(timePunches = false, equipmentUsers = false, jobs = false) }
        val useCases = login()
        useCases.taskUseCases.upsertTask(task = Task(title = "Mine", userUuid = FakeData.adminUser.uuid))

        val state = dashboardStore(useCases = useCases).stateFlow.first { it.tasks != null }

        assertNull(actual = state.time)
        assertNull(actual = state.equipments)
        assertNull(actual = state.sync)
    }

    /** Verifies that opening the tasks turns on the toggle for the current user's tasks and opens the task list. */
    @Test
    fun openTasksShowsMine() = runUnitTest {
        val store = dashboardStore(useCases = login())

        store.send(action = DashboardScreenAction.OpenTasks)
        testScheduler.advanceUntilIdle()

        assertEquals(expected = true, actual = AppFile.taskPreferences.load()?.showMine)
        assertEquals(expected = Screen.TaskList, actual = router.backStack.lastOrNull())
    }

    /** Verifies that a section with nothing to show is hidden: no time worked and not clocked in, no tasks to do, no linked equipments and no changes to sync. */
    @Test
    fun sectionsWithNothingToShowAreHidden() = runUnitTest {
        val store = dashboardStore(useCases = login())
        testScheduler.advanceUntilIdle()

        assertEquals(expected = DashboardScreenState(), actual = store.state)
    }
}
