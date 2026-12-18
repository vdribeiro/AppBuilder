package com.app.builder.ui.feature.task

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.link.LinkPickerAction

class TaskLinkPickerTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** Verifies that the picker applies the task list filters, searching and leaving out the deleted tasks, and keeps the picked tasks. */
    @Test
    fun pickerAppliesTaskFilters() = runUnitTest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val other = FakeData.task.copy(uuid = uuid(), title = "Pump")
        val deleted = FakeData.task.copy(uuid = uuid(), title = "Pump gone", deletedAt = now())
        listOf(FakeData.task, other, deleted).forEach { useCases.taskUseCases.upsertTask(task = it) }
        AppFile.taskPreferences.save { taskFilterDefaults.copy(search = "pump", showDeleted = true) }
        val store = store { taskLinkPickerStore(taskUseCases = useCases.taskUseCases, userUseCases = useCases.userUseCases, authenticationUseCases = useCases.authenticationUseCases) }

        val state = store.stateFlow.first { it.candidates.size == 2 && it.filters.search == "pump" }
        assertEquals(expected = listOf(element = other), actual = state.items.map { it.task })
        assertEquals(expected = emptySet(), actual = state.picked)

        store.send(action = LinkPickerAction.Open(picked = setOf(other.uuid)))
        assertEquals(expected = setOf(element = other.uuid), actual = store.state.picked)
        assertEquals(expected = listOf(element = other), actual = store.state.pickedCandidates.map { it.task })
    }
}
