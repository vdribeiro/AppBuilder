package com.app.builder.ui.navigation.nfc

import kotlinx.coroutines.Job
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.gateway.account.AccountUseCases
import com.app.builder.domain.gateway.account.TagResult
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.ui.store.Store

/**
 * Store backing the NFC screen, exposing whether the current user can write NFC tags and login instructions, and holding the selected tab, the text or instruction to write and the last tag read.
 * A login instruction gets a new tag secret from the server each time it is written.
 *
 * @param state The initial [NfcScreenState].
 * @property authenticationUseCases The use cases used to observe the current user's permissions.
 * @property accountUseCases The use cases used to create the tag secret of a login instruction.
 */
class NfcScreenStore(
    state: NfcScreenState,
    private val authenticationUseCases: AuthenticationUseCases,
    private val accountUseCases: AccountUseCases,
): Store<NfcScreenState, NfcScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Observes the current account and updates [NfcScreenState.writable] from its [PermissionType.NFC] permission, and [NfcScreenState.loginWritable] from that and its [PermissionType.ACCOUNT] permission.
     * A login instruction being written goes back to an open instruction once it can no longer be written.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        authenticationUseCases.observeCurrentAccount().observe(id = "current_account") { account ->
            val writable = account?.hasPermission(permissionType = PermissionType.NFC, permission = Permission.WRITE) ?: false
            val loginWritable = writable && account.hasPermission(permissionType = PermissionType.ACCOUNT, permission = Permission.WRITE)
            updateState { state ->
                val updated = state.copy(writable = writable, loginWritable = loginWritable)
                if (updated.kind in updated.kinds) updated else changeKind(state = updated, kind = NfcRecordKind.OPEN)
            }
        }

        Telemetry.info(tag = TAG, message = "Setup complete")
    }

    override fun reducer(state: NfcScreenState, action: NfcScreenAction) {
        super.reducer(state = state, action = action)
        when (action) {
            is NfcScreenAction.ChangeTab -> updateState { it.copy(tab = action.tab) }
            is NfcScreenAction.ChangeMode -> updateState { it.copy(mode = action.mode) }
            is NfcScreenAction.ChangeFormat -> updateState { it.copy(format = action.format) }
            is NfcScreenAction.ChangeType -> updateState { it.copy(type = action.type) }
            is NfcScreenAction.ChangeContent -> updateState { it.copy(content = action.content) }
            is NfcScreenAction.ChangeKind -> updateState { if (action.kind in it.kinds) changeKind(state = it, kind = action.kind) else it }
            is NfcScreenAction.ChangeEntityType -> updateState { if (action.entityType in it.entityTypes) it.copy(entityType = action.entityType, entity = null) else it }
            is NfcScreenAction.ChangeEntity -> updateState { if (it.entityPickable) it.copy(entity = action.entity) else it }
            is NfcScreenAction.ChangeTag -> updateState { it.copy(tag = action.tag) }
            NfcScreenAction.CreateTagSecret -> createTagSecret(state = state)
            NfcScreenAction.ClearTagSecret -> updateState { it.copy(tagSecret = null, tagSecretMessage = null) }
        }
    }

    /**
     * Creates a new tag secret for the account a login instruction logs in to, if it has one and is ready to be written, or sets the message telling why none was created.
     *
     * @param state The current screen state, providing the account to log in to.
     * @return The [Job] representing this execution, or `null` when there is nothing to create.
     */
    private fun createTagSecret(state: NfcScreenState): Job? {
        val userUuid = state.entity?.uuid?.takeIf { state.login && state.writeReady } ?: return null
        return launch(id = "createTagSecret") {
            updateState { it.copy(creatingTagSecret = true, tagSecret = null, tagSecretMessage = null) }
            val result = accountUseCases.createTag(userUuid = userUuid)
            updateState {
                it.copy(
                    creatingTagSecret = false,
                    tagSecret = (result as? TagResult.Created)?.secret,
                    tagSecretMessage = when (result) {
                        is TagResult.Created -> null
                        TagResult.NotAllowed -> "nfc_tag_secret_not_allowed"
                        TagResult.Failed -> "nfc_tag_secret_failed"
                    }
                )
            }
        }
    }

    /**
     * Changes the kind of instruction to write, clearing the picked entity when [kind] takes none or can't act on the type of entity,
     * and going back to the first type [kind] can act on in the latter case.
     *
     * @param state The state to change.
     * @param kind The kind of instruction to write.
     * @return The changed state.
     */
    private fun changeKind(state: NfcScreenState, kind: NfcRecordKind): NfcScreenState {
        val changed = state.copy(kind = kind)
        return when {
            changed.entityType !in changed.entityTypes -> changed.entityTypes.firstOrNull()?.let { changed.copy(entityType = it, entity = null) } ?: changed
            !changed.entityPickable -> changed.copy(entity = null)
            else -> changed
        }
    }

    companion object {
        private const val TAG = "NfcScreenStore"
    }
}
