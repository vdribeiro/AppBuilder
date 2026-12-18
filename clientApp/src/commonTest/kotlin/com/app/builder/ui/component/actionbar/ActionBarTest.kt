package com.app.builder.ui.component.actionbar

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.uuid.Uuid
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
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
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
     * Builds an account granted the given actions on buildings.
     *
     * @param actions The scope each action is granted in.
     * @return The account.
     */
    private fun buildingAccount(vararg actions: Pair<PermissionAction, PermissionScope>): Account =
        FakeData.account.copy(permissions = mapOf(PermissionType.BUILDING to actions.toMap()))

    /**
     * Asserts that exactly the given entity buttons are shown, besides the cancel button.
     *
     * @param tags The tags of the entity buttons expected.
     */
    private fun ComposeUiTest.assertEntityButtons(vararg tags: String) {
        val shown = tags.toSet() + "action_cancel"
        entityButtons.forEach { tag -> if (tag in shown) onNodeWithTag(testTag = tag).assertIsDisplayed() else onNodeWithTag(testTag = tag).assertDoesNotExist() }
    }

    /**
     * Renders an action bar offering every entity button, for the given session.
     *
     * @param user The signed in user, or `null` when no user is signed in.
     * @param account The signed in user's account, or `null` when no user is signed in.
     * @param entityType Entity the actions are checked against.
     * @param mine Whether the current row is one of the account's own.
     * @param ownerUuid The user the current row holds.
     * @param linksEditable Whether the account can edit the links of the current row.
     * @param deleted Whether the current row is deleted.
     */
    private fun ComposeUiTest.setActionBar(
        user: User?,
        account: Account?,
        entityType: EntityType? = EntityType.TASK,
        mine: Boolean = false,
        ownerUuid: Uuid? = null,
        linksEditable: Boolean = false,
        deleted: Boolean = false,
    ) {
        val sessionStore = Store<SessionState, Unit>(initialState = SessionState(loaded = true, user = user, account = account))
        setUI {
            ActionBar(
                sessionStore = sessionStore,
                entityType = entityType,
                mine = mine,
                ownerUuid = ownerUuid,
                linksEditable = linksEditable,
                deleted = deleted,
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

    /** Verifies that a user granted every action on the entity is offered every entity button, and that their avatar opens the user profile. */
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

    /** Verifies that editable links offer editing and saving, while adding and deleting still need their action on the entity. */
    @Test
    fun editableLinks() = runUITest {
        setActionBar(user = FakeData.user, account = FakeData.account, linksEditable = true)

        assertEntityButtons("action_edit", "action_save")
    }

    /** Verifies that the create action alone offers the add and the save buttons. */
    @Test
    fun createAction() = runUITest {
        setActionBar(user = FakeData.user, account = buildingAccount(PermissionAction.CREATE to PermissionScope.ALL), entityType = EntityType.BUILDING)

        assertEntityButtons("action_add", "action_save")
    }

    /** Verifies that the add button is offered when the create action is granted on the account's own rows only. */
    @Test
    fun createActionOnOwnRows() = runUITest {
        val account = FakeData.account.copy(permissions = mapOf(PermissionType.TIME_PUNCH to mapOf(PermissionAction.CREATE to PermissionScope.MINE)))
        setActionBar(user = FakeData.user, account = account, entityType = EntityType.TIME_PUNCH)

        assertEntityButtons("action_add", "action_save")
    }

    /** Verifies that the edit action alone offers the edit and the save buttons. */
    @Test
    fun editAction() = runUITest {
        setActionBar(user = FakeData.user, account = buildingAccount(PermissionAction.EDIT to PermissionScope.ALL), entityType = EntityType.BUILDING)

        assertEntityButtons("action_edit", "action_save")
    }

    /** Verifies that the delete action alone offers only the delete toggle on a row that is not deleted. */
    @Test
    fun deleteAction() = runUITest {
        setActionBar(user = FakeData.user, account = buildingAccount(PermissionAction.DELETE to PermissionScope.ALL), entityType = EntityType.BUILDING)

        assertEntityButtons("action_delete")
    }

    /** Verifies that the delete toggle of a deleted row needs the edit action: it is hidden with the delete action alone and shown with the edit action alone. */
    @Test
    fun restoreNeedsEditAction() = runUITest {
        var account by mutableStateOf(value = buildingAccount(PermissionAction.DELETE to PermissionScope.ALL))
        setUI {
            ActionBar(
                sessionStore = Store<SessionState, Unit>(initialState = SessionState(loaded = true, user = FakeData.user, account = account)),
                entityType = EntityType.BUILDING,
                deleted = true,
                onDeleteClick = {},
            )
        }
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()

        account = buildingAccount(PermissionAction.EDIT to PermissionScope.ALL)
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed()
    }

    /** Verifies that edit and delete actions granted on the account's own rows offer nothing on a row that is not the account's. */
    @Test
    fun ownRowsActionsOnAnotherRow() = runUITest {
        setActionBar(
            user = FakeData.user,
            account = buildingAccount(PermissionAction.EDIT to PermissionScope.MINE, PermissionAction.DELETE to PermissionScope.MINE),
            entityType = EntityType.BUILDING
        )

        assertEntityButtons()
    }

    /** Verifies that edit and delete actions granted on the account's own rows offer editing, saving and deleting on a row that is the account's, and not adding. */
    @Test
    fun ownRowsActionsOnOwnRow() = runUITest {
        setActionBar(
            user = FakeData.user,
            account = buildingAccount(PermissionAction.EDIT to PermissionScope.MINE, PermissionAction.DELETE to PermissionScope.MINE),
            entityType = EntityType.BUILDING,
            mine = true
        )

        assertEntityButtons("action_edit", "action_save", "action_delete")
    }

    /** Verifies that a row holding the user of the account is one of the account's own, and a row holding another user is not. */
    @Test
    fun ownerMakesRowOwn() = runUITest {
        val account = FakeData.account.copy(
            permissions = mapOf(PermissionType.TIME_PUNCH to mapOf(PermissionAction.EDIT to PermissionScope.MINE, PermissionAction.DELETE to PermissionScope.MINE))
        )
        var ownerUuid by mutableStateOf(value = FakeData.adminUser.uuid)
        setUI {
            ActionBar(
                sessionStore = Store<SessionState, Unit>(initialState = SessionState(loaded = true, user = FakeData.user, account = account)),
                entityType = EntityType.TIME_PUNCH,
                ownerUuid = ownerUuid,
                onEditClick = {},
                onDeleteClick = {},
            )
        }
        onNodeWithTag(testTag = "action_edit").assertDoesNotExist()
        onNodeWithTag(testTag = "action_delete").assertDoesNotExist()

        ownerUuid = FakeData.user.uuid
        onNodeWithTag(testTag = "action_edit").assertIsDisplayed()
        onNodeWithTag(testTag = "action_delete").assertIsDisplayed()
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
