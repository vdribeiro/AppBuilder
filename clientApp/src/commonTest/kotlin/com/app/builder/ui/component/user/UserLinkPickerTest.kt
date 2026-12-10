package com.app.builder.ui.component.user

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.flow.first
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.gateway.authentication.toAccountSchema
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.link.LinkPickerAction

class UserLinkPickerTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** Verifies that the picker applies the user list filters, searching and leaving out the deleted users, and ticks the picked users. */
    @Test
    fun pickerAppliesUserFilters() = runUnitTest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val other = FakeData.user.copy(uuid = uuid(), name = "Jane Doe")
        val deleted = FakeData.user.copy(uuid = uuid(), name = "Jane Gone", deletedAt = now())
        listOf(FakeData.user, other, deleted).forEach { useCases.userUseCases.upsertUser(user = it) }
        AppFile.UserPreferences.save { userFilterDefaults.copy(search = "jane", showDeleted = true) }
        val store = store { userLinkPickerStore(userUseCases = useCases.userUseCases) }

        val state = store.stateFlow.first { state -> state.candidates.any { it.uuid == other.uuid } && state.filters.search == "jane" }
        assertEquals(expected = listOf(other.uuid.toString()), actual = state.items.map { it.uuid })
        assertEquals(expected = listOf<Boolean?>(false), actual = state.items.map { it.checked })

        store.send(action = LinkPickerAction.Open(picked = setOf(other.uuid)))
        assertEquals(expected = listOf<Boolean?>(true), actual = store.state.items.map { it.checked })
        assertEquals(expected = listOf(element = other), actual = store.state.pickedCandidates)
    }

    /** Verifies that the account picker lists only the users that are not deleted and have an active account. */
    @Test
    fun accountPickerListsUsersWithAnActiveAccount() = runUnitTest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val accountDao = dependency.get().database.accountQueries
        val disabled = FakeData.user.copy(uuid = uuid(), name = "Jane Disabled")
        val without = FakeData.user.copy(uuid = uuid(), name = "Jane Without")
        val deleted = FakeData.user.copy(uuid = uuid(), name = "Jane Gone", deletedAt = now())
        listOf(FakeData.user, disabled, without, deleted).forEach { useCases.userUseCases.upsertUser(user = it) }
        listOf(
            FakeData.account,
            FakeData.account.copy(userUuid = disabled.uuid, username = "disabled", deletedAt = now()),
            FakeData.account.copy(userUuid = deleted.uuid, username = "gone"),
        ).forEach { accountDao.upsertAccount(Account = it.toAccountSchema()) }
        val store = store { accountLinkPickerStore(userUseCases = useCases.userUseCases, accountUseCases = useCases.accountUseCases) }

        val state = store.stateFlow.first { state -> state.candidates.any { it.uuid == FakeData.user.uuid } }

        assertEquals(expected = setOf(FakeData.adminUser.uuid, FakeData.user.uuid), actual = state.candidates.map { it.uuid }.toSet())
    }

    /** Verifies that a single picker keeps at most one user ticked, ticking a user in place of the other and unticking it when clicked again. */
    @Test
    fun singlePickerKeepsOneUserTicked() = runUnitTest {
        val useCases = dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
        useCases.authenticationUseCases.login(credentials = FakeData.adminCredentials)
        val other = FakeData.user.copy(uuid = uuid(), name = "Jane Doe")
        listOf(FakeData.user, other).forEach { useCases.userUseCases.upsertUser(user = it) }
        val store = store { userLinkPickerStore(userUseCases = useCases.userUseCases, single = true) }
        store.stateFlow.first { state -> state.candidates.any { it.uuid == other.uuid } }

        store.send(action = LinkPickerAction.Open(picked = setOf(FakeData.user.uuid)))
        store.send(action = LinkPickerAction.Toggle(uuid = other.uuid))
        assertEquals(expected = listOf(element = other), actual = store.state.pickedCandidates)

        store.send(action = LinkPickerAction.Toggle(uuid = other.uuid))
        assertEquals(expected = emptyList(), actual = store.state.pickedCandidates)
    }
}
