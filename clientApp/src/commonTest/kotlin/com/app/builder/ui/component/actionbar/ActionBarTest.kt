package com.app.builder.ui.component.actionbar

import kotlin.test.Test
import kotlin.test.assertEquals
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.ComposeUiTest
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import com.app.builder.core.config.ClientFlags
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.user.User
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.ui.component.filters.FiltersAction
import com.app.builder.ui.component.filters.FiltersState
import com.app.builder.ui.feature.account.SessionState
import com.app.builder.ui.navigation.Screen
import com.app.builder.ui.store.Store

class ActionBarTest: TestCase() {

    /** Every entity button tag. */
    private val entityButtons = listOf("action_add", "action_edit", "action_save", "action_cancel", "action_delete")

    /**
     * Renders an action bar offering every entity button, for the given session.
     *
     * @param user The signed in user, or `null` when no user is signed in.
     * @param account The signed in user's account, or `null` when no user is signed in.
     * @param entityType Entity the write permission is checked against.
     * @param editEntityTypes Further entities whose write permission also allows editing.
     */
    private fun ComposeUiTest.setActionBar(user: User?, account: Account?, entityType: EntityType? = EntityType.TASK, editEntityTypes: Set<EntityType> = emptySet()) {
        val sessionStore = Store<SessionState, Unit>(initialState = SessionState(loaded = true, user = user, account = account))
        setUI {
            ActionBar(
                sessionStore = sessionStore,
                entityType = entityType,
                editEntityTypes = editEntityTypes,
                onAddClick = {},
                onEditClick = {},
                onSaveClick = {},
                onCancelClick = {},
                onDeleteClick = {},
            )
        }
    }

    /** Verifies that unsynced work shows the not synced icon while the session is valid. */
    @Test
    fun notSyncedIcon() = runUITest {
        setUI { ActionBar(sessionStore = Store<SessionState, Unit>(initialState = SessionState(loaded = true, user = FakeData.adminUser, account = FakeData.adminAccount, synced = false))) }

        onNodeWithTag(testTag = "status_not_synced", useUnmergedTree = true).assertIsDisplayed()
        onNodeWithTag(testTag = "status_session_expired", useUnmergedTree = true).assertDoesNotExist()
    }

    /** Verifies that an expired session shows the session warning in place of the not synced icon, since nothing syncs until the user logs in again. */
    @Test
    fun sessionExpiredWarning() = runUITest {
        setUI { ActionBar(sessionStore = Store<SessionState, Unit>(initialState = SessionState(loaded = true, user = FakeData.adminUser, account = FakeData.adminAccount, synced = false, sessionExpired = true))) }

        onNodeWithTag(testTag = "status_session_expired", useUnmergedTree = true).assertIsDisplayed()
        onNodeWithTag(testTag = "status_not_synced", useUnmergedTree = true).assertDoesNotExist()
    }

    /** Verifies that a logged out user sees no status icons, whatever the session reports. */
    @Test
    fun loggedOutStatusIcons() = runUITest {
        setUI { ActionBar(sessionStore = Store<SessionState, Unit>(initialState = SessionState(loaded = true, synced = false, clockTrusted = false, sessionExpired = true))) }

        onNodeWithTag(testTag = "status_not_synced", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(testTag = "status_clock_untrusted", useUnmergedTree = true).assertDoesNotExist()
        onNodeWithTag(testTag = "status_session_expired", useUnmergedTree = true).assertDoesNotExist()
    }

    /** Verifies that a logged out user is offered the login button, which opens the login screen, and only the cancel button among the entity ones. */
    @Test
    fun loggedOut() = runUITest {
        setActionBar(user = null, account = null)

        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()
        (entityButtons - "action_cancel").forEach { onNodeWithTag(testTag = it).assertDoesNotExist() }
        onNodeWithTag(testTag = "action_login").assertIsDisplayed().performClick()
        assertEquals(expected = listOf(Screen.Login), actual = router.backStack.toList())
    }

    /** Verifies that a user with write permission on the entity is offered every entity button, and that their avatar opens the user profile. */
    @Test
    fun writePermission() = runUITest {
        setActionBar(user = FakeData.adminUser, account = FakeData.adminAccount)

        entityButtons.forEach { onNodeWithTag(testTag = it).assertIsDisplayed() }
        onNodeWithTag(testTag = "action_login").assertDoesNotExist()
        onNodeWithTag(testTag = "action_avatar").assertIsDisplayed().performClick()
        assertEquals(expected = listOf(Screen.UserProfile), actual = router.backStack.toList())
    }

    /** Verifies that the report button is shown while the reports flag is on, to a user without any permission too, and hidden while the flag is off. */
    @Test
    fun reportButtonNeedsTheReportsFlag() = runUITest {
        var clicks = 0
        val sessionStore = Store<SessionState, Unit>(initialState = SessionState(loaded = true, user = FakeData.user, account = FakeData.account.copy(permissions = emptyMap())))
        setUI { ActionBar(sessionStore = sessionStore, entityType = EntityType.TIME_PUNCH, onReportClick = { clicks++ }) }

        onNodeWithTag(testTag = "action_report").assertDoesNotExist()

        ClientFlags.set { it.copy(reports = true) }
        waitForIdle()
        onNodeWithTag(testTag = "action_report").assertContentDescriptionEquals("action_bar_report").performClick()
        assertEquals(expected = 1, actual = clicks)
    }

    /** Verifies that the avatar, the entity buttons and the status icons each carry an accessibility label. */
    @Test
    fun accessibilityLabels() = runUITest {
        val sessionStore = Store<SessionState, Unit>(initialState = SessionState(loaded = true, user = FakeData.adminUser, account = FakeData.adminAccount, synced = false))
        setUI {
            ActionBar(
                sessionStore = sessionStore,
                entityType = EntityType.TASK,
                onAddClick = {},
                onEditClick = {},
                onSaveClick = {},
                onCancelClick = {},
                onDeleteClick = {},
            )
        }

        mapOf(
            "action_avatar" to "action_bar_profile",
            "action_add" to "action_bar_add",
            "action_edit" to "action_bar_edit",
            "action_save" to "action_bar_save",
            "action_cancel" to "action_bar_cancel",
            "action_delete" to "action_bar_delete",
        ).forEach { (tag, label) -> onNodeWithTag(testTag = tag).assertContentDescriptionEquals(label) }
        onNodeWithTag(testTag = "status_not_synced", useUnmergedTree = true).assertContentDescriptionEquals("status_not_synced")
    }

    /** Verifies that a user with only read permission on the entity is offered only the cancel button among the entity ones. */
    @Test
    fun readPermission() = runUITest {
        setActionBar(user = FakeData.user, account = FakeData.account)

        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()
        (entityButtons - "action_cancel").forEach { onNodeWithTag(testTag = it).assertDoesNotExist() }
    }

    /** Verifies that write permission on a further editable entity offers editing and saving, while adding and deleting still need it on the entity. */
    @Test
    fun editPermission() = runUITest {
        setActionBar(user = FakeData.user, account = FakeData.account.copy(permissions = mapOf(PermissionType.DEVICE_LOCATION to Permission.WRITE)), editEntityTypes = setOf(EntityType.DEVICE_LOCATION))

        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_save").assertIsDisplayed()
        onNodeWithTag(testTag = "action_add").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()
    }

    /** Verifies that without an entity to check permissions against, only the cancel button is offered among the entity ones. */
    @Test
    fun withoutEntity() = runUITest {
        setActionBar(user = FakeData.adminUser, account = FakeData.adminAccount, entityType = null)

        onNodeWithTag(testTag = "action_cancel").assertIsDisplayed()
        (entityButtons - "action_cancel").forEach { onNodeWithTag(testTag = it).assertDoesNotExist() }
    }

    /** Verifies that the filters only show while a filters store is given. */
    @Test
    fun filters() = runUITest {
        val sessionStore = Store<SessionState, Unit>(initialState = SessionState(loaded = true))
        val filtersStore = Store<FiltersState, FiltersAction>(initialState = FiltersState())
        var withFilters by mutableStateOf(value = false)
        setUI { ActionBar(sessionStore = sessionStore, filtersStore = filtersStore.takeIf { withFilters }) }

        onNodeWithTag(testTag = "action_expand").assertDoesNotExist()
        withFilters = true
        onNodeWithTag(testTag = "action_expand").assertIsDisplayed()
    }
}
