package com.app.builder.ui.component.timepunch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Instant
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.TimePunch
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.link.LinkPickerAction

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
}
