package com.app.builder.ui.component.timepunch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.TimePunch
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPickerAction
import com.app.builder.ui.store.Store

class TimePunchLinkPickerTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true) }
    }

    /** Verifies that the picker applies the time punch list filters, searching and leaving out the deleted time punches, names each user and ticks the picked time punches. */
    @Test
    fun pickerAppliesTimePunchFilters() = runUnitTest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val manual = TimePunch(userUuid = FakeData.adminUser.uuid, time = Instant.parse(input = "2020-01-01T09:00:00Z"))
        val nfc = TimePunch(userUuid = FakeData.adminUser.uuid, time = Instant.parse(input = "2021-06-01T18:00:00Z"), source = TimePunch.Source.NFC)
        val deleted = nfc.copy(uuid = uuid(), deletedAt = now())
        listOf(manual, nfc, deleted).forEach { useCases.timePunchUseCases.upsertTimePunch(timePunch = it) }
        AppFile.TimePunchPreferences.save { timePunchFilterDefaults.copy(search = "nfc", showDeleted = true) }
        val store = store {
            timePunchLinkPickerStore(
                timePunchUseCases = useCases.timePunchUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases
            )
        }

        val state = store.stateFlow.first { it.candidates.size == 2 && it.candidates.all { candidate -> candidate.userName != null } && it.filters.search == "nfc" }
        assertEquals(expected = listOf(nfc.uuid.toString()), actual = state.items.map { it.uuid })
        assertEquals(expected = listOf<String?>(FakeData.adminUser.name), actual = state.items.map { it.userName })
        assertEquals(expected = listOf<Boolean?>(false), actual = state.items.map { it.checked })

        store.send(action = LinkPickerAction.Open(picked = setOf(nfc.uuid)))
        assertEquals(expected = listOf<Boolean?>(true), actual = store.state.items.map { it.checked })
        assertEquals(expected = listOf(element = nfc.uuid), actual = store.state.pickedCandidates.map { it.timePunch.uuid })
    }

    /** Verifies that saving the picker, with its filters expanded, confirms the ticked time punches as links named by their user and time. */
    @Test
    fun pickerConfirmsTickedTimePunchesAsLinks() = runUITest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val timePunch = TimePunch(userUuid = FakeData.adminUser.uuid, time = Instant.parse(input = "2020-01-01T09:00:00Z"))
        useCases.timePunchUseCases.upsertTimePunch(timePunch = timePunch)
        val store = store {
            timePunchLinkPickerStore(
                timePunchUseCases = useCases.timePunchUseCases,
                userUseCases = useCases.userUseCases,
                authenticationUseCases = useCases.authenticationUseCases
            )
        }
        var confirmed: List<Link>? = null

        setUI {
            TimePunchLinkPicker(
                store = store,
                filtersStore = Store<FiltersState, FiltersAction>(initialState = FiltersState(filtersExpanded = true)),
                title = "nfc_pick_entity",
                onConfirm = { confirmed = it }
            )
        }
        waitUntil { store.state.items.singleOrNull()?.userName != null }
        store.send(action = LinkPickerAction.Open(picked = emptySet()))
        waitForIdle()
        onNodeWithTag(testTag = "time_punch_row_0").performClick()
        waitUntil { store.state.picked.toSet() == setOf(element = timePunch.uuid) }
        onNode(matcher = hasTestTag(testTag = "action_save") and hasAnyAncestor(matcher = hasTestTag(testTag = "time_punch_picker"))).performClick()
        waitUntil { confirmed != null }

        val link = assertNotNull(actual = confirmed).single()
        assertEquals(expected = timePunch.uuid, actual = link.uuid)
        assertEquals(expected = FakeData.adminUser.name, actual = link.name.substringBefore(delimiter = " · "))
    }
}
