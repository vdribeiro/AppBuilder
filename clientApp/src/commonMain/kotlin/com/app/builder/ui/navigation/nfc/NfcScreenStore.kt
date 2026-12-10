package com.app.builder.ui.navigation.nfc

import kotlinx.coroutines.Job
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.ui.store.Store

/**
 * Store backing the NFC screen, exposing whether the current user can write NFC tags and holding the selected tab, the text or instruction to write and the last tag read.
 *
 * @param state The initial [NfcScreenState].
 * @property authenticationUseCases The use cases used to observe the current user's permissions.
 */
class NfcScreenStore(
    state: NfcScreenState,
    private val authenticationUseCases: AuthenticationUseCases,
): Store<NfcScreenState, NfcScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Observes the current account and updates [NfcScreenState.writable] from its [PermissionType.NFC] permission.
     *
     * @return The [Job] representing this execution.
     */
    private fun setup(): Job = launch(id = "setup") {
        Telemetry.info(tag = TAG, message = "Setup")

        authenticationUseCases.observeCurrentAccount().observe(id = "current_account") { account ->
            val writable = account?.hasPermission(permissionType = PermissionType.NFC, permission = Permission.WRITE) ?: false
            updateState { it.copy(writable = writable) }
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
            is NfcScreenAction.ChangeKind -> updateState { changeKind(state = it, kind = action.kind) }
            is NfcScreenAction.ChangeEntityType -> updateState { if (action.entityType in it.entityTypes) it.copy(entityType = action.entityType, entity = null) else it }
            is NfcScreenAction.ChangeEntity -> updateState { if (it.entityPickable) it.copy(entity = action.entity) else it }
            is NfcScreenAction.ChangeTag -> updateState { it.copy(tag = action.tag) }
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
