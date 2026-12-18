package com.app.builder.ui.navigation.nfc

import kotlin.math.round
import kotlinx.coroutines.Job
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.devicelocation.getLastKnownLocation
import com.app.builder.core.nfc.NfcRecord
import com.app.builder.core.nfc.NfcTag
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.domain.EntityType
import com.app.builder.domain.gateway.account.AccountUseCases
import com.app.builder.domain.gateway.account.TagResult
import com.app.builder.domain.gateway.authentication.AuthenticationUseCases
import com.app.builder.domain.gateway.registeredcode.RegisteredCodeUseCases
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.ui.store.Store
import com.app.builder.core.devicelocation.DeviceLocation as DeviceLocationFix

/**
 * Store backing the NFC screen, exposing whether the current user can write NFC tags and login instructions, and holding the selected tab, the text or instruction to write and the last tag read.
 * An instruction that logs in to an account gets a new tag secret from the server each time it is written.
 * While the registered codes flag is on, the tag an instruction is written to is registered with what the instruction does, and the registration of the last tag read is shown.
 *
 * @param state The initial [NfcScreenState].
 * @property authenticationUseCases The use cases used to observe the current user's permissions.
 * @property accountUseCases The use cases used to create the tag secret of a login instruction.
 * @property registeredCodeUseCases The use cases used to observe, register and unregister tags.
 * @property lastKnownLocation Returns the last known location of this device, or `null` when there is none.
 */
class NfcScreenStore(
    state: NfcScreenState,
    private val authenticationUseCases: AuthenticationUseCases,
    private val accountUseCases: AccountUseCases,
    private val registeredCodeUseCases: RegisteredCodeUseCases,
    private val lastKnownLocation: suspend () -> DeviceLocationFix? = ::getLastKnownLocation,
): Store<NfcScreenState, NfcScreenAction>(initialState = state) {
    init {
        setup()
    }

    /**
     * Observes the current account and updates [NfcScreenState.writable] from its [PermissionType.NFC] permission, and [NfcScreenState.loginWritable] from that and its [PermissionType.ACCOUNT] permission.
     * A picked account is cleared once it can no longer be picked.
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
                if (updated.entityPickable) updated else updated.copy(entity = null)
            }
        }

        ClientFlags.flow.observe(id = "client_flags") { flags ->
            updateState { it.copy(registrable = flags.registeredCodes) }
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
            is NfcScreenAction.ChangeTag -> changeTag(tag = action.tag)
            is NfcScreenAction.ChangeRegister -> changeRegister(register = action.register)
            is NfcScreenAction.ChangeLatitude -> updateState { it.copy(latitude = action.latitude) }
            is NfcScreenAction.ChangeLongitude -> updateState { it.copy(longitude = action.longitude) }
            NfcScreenAction.UseLocation -> useLocation(report = true)
            NfcScreenAction.LocationPermissionDenied -> updateState { it.copy(registrationMessage = "device_location_permission_denied") }
            is NfcScreenAction.TagWritten -> tagWritten(state = state, id = action.id, records = action.records)
            NfcScreenAction.RemoveRegistration -> removeRegistration(state = state)
            NfcScreenAction.ClearRegistrationMessage -> updateState { it.copy(registrationMessage = null) }
            NfcScreenAction.CreateTagSecret -> createTagSecret(state = state)
            NfcScreenAction.ClearTagSecret -> updateState { it.copy(tagSecret = null, tagSecretMessage = null) }
        }
    }

    /**
     * Creates a new tag secret for the account the instruction logs in to, if it logs in to one and is ready to be written, or sets the message telling why none was created.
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
     * Sets [tag] as the last tag read, clears [NfcScreenState.registeredCode] and observes the registration of [tag].
     *
     * @param tag The tag that was read.
     * @return The [Job] representing this execution.
     */
    private fun changeTag(tag: NfcTag): Job {
        updateState { it.copy(tag = tag, registeredCode = null) }
        return observeRegistration(id = tag.id)
    }

    /**
     * Observes the registration of the tag with the serial number [id] into [NfcScreenState.registeredCode], which stays `null` for a tag without a serial number.
     *
     * @param id The serial number of the tag, or an empty string if the tag's type exposes none.
     * @return The [Job] representing this execution.
     */
    private fun observeRegistration(id: String): Job = when {
        id.isBlank() -> launch(id = "registered_code") {}
        else -> registeredCodeUseCases.observeRegisteredCode(type = RegisteredCode.Type.NFC, identifier = id).observe(id = "registered_code") { registeredCode ->
            updateState { if (it.tag?.id == id) it.copy(registeredCode = registeredCode) else it }
        }
    }

    /**
     * Changes whether the tag an instruction is written to is registered. Turning it on fills the coordinates of its place with the last known location of this device, when there is one, and turning it off clears them.
     *
     * @param register Whether the tag is registered.
     * @return The [Job] representing this execution, or `null` when it is turned off.
     */
    private fun changeRegister(register: Boolean): Job? {
        updateState { it.copy(register = register, latitude = "", longitude = "") }
        return if (register) useLocation(report = false) else null
    }

    /**
     * Fills the coordinates of the place with the last known location of this device, rounded to six decimal places.
     *
     * @param report Whether [NfcScreenState.registrationMessage] is set when there is no last known location.
     * @return The [Job] representing this execution.
     */
    private fun useLocation(report: Boolean): Job = launch(id = "useLocation") {
        val location = lastKnownLocation() ?: run {
            if (report) updateState { it.copy(registrationMessage = "device_location_unavailable") }
            return@launch
        }
        updateState { it.copy(latitude = location.latitude.rounded().toString(), longitude = location.longitude.rounded().toString()) }
    }

    /**
     * Rounds this coordinate to six decimal places, about 10 cm.
     *
     * @return The rounded coordinate.
     */
    private fun Double.rounded(): Double = round(x = this * 1_000_000) / 1_000_000

    /**
     * Registers the tag that was written with what its instruction does and the place of [NfcScreenState.latitude] and [NfcScreenState.longitude], if any, or removes its registration when it is not to be registered.
     * A tag without a serial number is not registered, which sets [NfcScreenState.registrationMessage].
     *
     * @param state The screen state at the time the tag was written.
     * @param id The serial number of the tag, or an empty string if the tag's type exposes none.
     * @param records The records written to the tag.
     * @return The [Job] representing this execution, or `null` when tags can't be registered.
     */
    private fun tagWritten(state: NfcScreenState, id: String, records: List<NfcRecord>): Job? {
        if (!state.registrable) return null
        val registration = records.firstNotNullOfOrNull { it.toRegisteredCode(identifier = id) }?.takeIf { state.register && state.mode == NfcWriteMode.INSTRUCTION }
        return launch(id = "tagWritten") {
            when {
                id.isBlank() -> if (registration != null) updateState { it.copy(registrationMessage = "nfc_register_no_identifier") }
                registration == null -> registeredCodeUseCases.unregisterCode(type = RegisteredCode.Type.NFC, identifier = id)
                else -> registeredCodeUseCases.registerCode(registeredCode = registration.copy(latitude = state.latitude.toDoubleOrNull(), longitude = state.longitude.toDoubleOrNull()))
            }
        }
    }

    /**
     * Removes the registration of the last tag read, while it can be removed.
     *
     * @param state The screen state at the time the removal was requested.
     * @return The [Job] representing this execution, or `null` when there is nothing to remove.
     */
    private fun removeRegistration(state: NfcScreenState): Job? {
        val registeredCode = state.registeredCode?.takeIf { state.registrationRemovable } ?: return null
        return launch(id = "removeRegistration") {
            registeredCodeUseCases.unregisterCode(type = registeredCode.type, identifier = registeredCode.identifier)
        }
    }

    /**
     * Maps this record to the registration of the tag it is written to.
     *
     * @receiver The record written to the tag.
     * @param identifier The serial number of the tag.
     * @return The registration, or `null` for a record that is not an instruction of this app.
     */
    private fun NfcRecord.toRegisteredCode(identifier: String): RegisteredCode? = when (this) {
        is NfcRecord.Open -> RegisteredCode(identifier = identifier, instruction = RegisteredCode.Instruction.OPEN, entityType = entityType, entityUuid = entityUuid)
        is NfcRecord.Upsert -> RegisteredCode(identifier = identifier, instruction = RegisteredCode.Instruction.CREATE, entityType = entityType, entityUuid = entityUuid)
        is NfcRecord.Login -> RegisteredCode(identifier = identifier, instruction = RegisteredCode.Instruction.OPEN, entityType = EntityType.ACCOUNT, entityUuid = userUuid)
        is NfcRecord.Raw -> null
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
