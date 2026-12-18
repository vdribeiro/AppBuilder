package com.app.builder.ui.navigation.nfc

import com.app.builder.core.nfc.NfcRecord
import com.app.builder.core.nfc.NfcTag
import com.app.builder.domain.EntityType
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.ui.component.link.Link

/** Actions that can be dispatched to the NFC screen store. */
sealed interface NfcScreenAction {
    /**
     * Changes the selected tab.
     *
     * @param tab The tab to select.
     */
    data class ChangeTab(val tab: NfcTab): NfcScreenAction
    /**
     * Changes what is written to a tag.
     *
     * @param mode What to write.
     */
    data class ChangeMode(val mode: NfcWriteMode): NfcScreenAction
    /**
     * Changes the format of the custom record to write.
     *
     * @param format The format of the custom record.
     */
    data class ChangeFormat(val format: NfcRecord.Raw.Format): NfcScreenAction
    /**
     * Changes the mime type of the custom record to write.
     *
     * @param type The mime type of the custom record.
     */
    data class ChangeType(val type: String): NfcScreenAction
    /**
     * Changes the content of the custom record to write.
     *
     * @param content The content of the custom record.
     */
    data class ChangeContent(val content: String): NfcScreenAction
    /**
     * Changes the kind of instruction to write, clearing the picked entity when the new kind takes none,
     * and going back to the first of [NfcScreenState.entityTypes] when the new kind can't act on the type of entity.
     *
     * @param kind The kind of instruction to write.
     */
    data class ChangeKind(val kind: NfcRecordKind): NfcScreenAction
    /**
     * Changes the type of entity the instruction acts on, clearing the picked entity.
     *
     * @param entityType The type of entity, ignored unless it is one of [NfcScreenState.entityTypes] for the current kind.
     */
    data class ChangeEntityType(val entityType: EntityType): NfcScreenAction
    /**
     * Changes the entity the instruction acts on, while [NfcScreenState.entityPickable].
     *
     * @param entity The picked entity, or `null` to open the list of the entity type.
     */
    data class ChangeEntity(val entity: Link?): NfcScreenAction
    /**
     * Changes the tag shown as the last one read.
     *
     * @param tag The tag that was read.
     */
    data class ChangeTag(val tag: NfcTag): NfcScreenAction
    /**
     * Changes whether the tag an instruction is written to is registered.
     *
     * @param register Whether the tag is registered. Turning it on fills the coordinates of its place with the last known location of this device, when there is one, and turning it off clears them.
     */
    data class ChangeRegister(val register: Boolean): NfcScreenAction
    /**
     * Changes the latitude of the place the tag an instruction is written to is registered with.
     *
     * @param latitude The latitude as typed.
     */
    data class ChangeLatitude(val latitude: String): NfcScreenAction
    /**
     * Changes the longitude of the place the tag an instruction is written to is registered with.
     *
     * @param longitude The longitude as typed.
     */
    data class ChangeLongitude(val longitude: String): NfcScreenAction
    /** Fills the coordinates of the place with the last known location of this device, or sets [NfcScreenState.registrationMessage] when there is none. */
    data object UseLocation: NfcScreenAction
    /** Sets [NfcScreenState.registrationMessage] to tell that the location permission was denied. */
    data object LocationPermissionDenied: NfcScreenAction
    /**
     * Registers the tag that was written with what its instruction does, while [NfcScreenState.registrable] and [NfcScreenState.register], and removes its registration otherwise.
     *
     * @param id The serial number of the tag, or an empty string if the tag's type exposes none.
     * @param records The records written to the tag.
     */
    data class TagWritten(val id: String, val records: List<NfcRecord>): NfcScreenAction
    /** Removes the registration of the last tag read, while [NfcScreenState.registrationRemovable]. */
    data object RemoveRegistration: NfcScreenAction
    /** Clears the message about the registration of the tag that was written, once the screen showed it. */
    data object ClearRegistrationMessage: NfcScreenAction
    /** Creates a new tag secret for the account the instruction logs in to, which [NfcScreenState.record] then carries. The tag holding the previous secret stops working. */
    data object CreateTagSecret: NfcScreenAction
    /** Clears the tag secret and the message telling why none was created, once the screen started writing the secret or showed the message. */
    data object ClearTagSecret: NfcScreenAction
}

/**
 * The tabs of the NFC screen.
 *
 * @property translationKey The translation key of the tab's label.
 */
enum class NfcTab(val translationKey: String) {
    /** Scans tags and shows the last tag read. */
    READ(translationKey = "nfc_scan"),
    /** Writes an instruction or a custom record to a tag. */
    WRITE(translationKey = "nfc_write")
}

/**
 * What can be written to a tag.
 *
 * @property translationKey The translation key of the mode's label.
 */
enum class NfcWriteMode(val translationKey: String) {
    /** An instruction for this app. */
    INSTRUCTION(translationKey = "nfc_write_mode_instruction"),
    /** A custom record for any app. */
    CUSTOM(translationKey = "nfc_write_mode_custom")
}

/**
 * The kinds of instruction that can be written to a tag.
 *
 * @property translationKey The translation key of the kind's label.
 */
enum class NfcRecordKind(val translationKey: String) {
    /** Opens the list of an entity type, or one entity of it. Opening an account logs in to it. */
    OPEN(translationKey = "nfc_record_open"),
    /** Creates a new entity of an entity type. */
    UPSERT(translationKey = "nfc_record_upsert")
}

/**
 * State for the NFC screen.
 *
 * @property writable Whether the current user can write NFC tags.
 * @property loginWritable Whether the current user can write an instruction that logs in to an account: it can write NFC tags and has the account write permission, which creating the tag of an account takes.
 * @property tab The selected tab.
 * @property mode What is written to a tag.
 * @property format The format of the custom record to write.
 * @property type The mime type of the custom record to write, used by a [NfcRecord.Raw.Format.MIME] record.
 * @property content The content of the custom record to write.
 * @property kind The kind of instruction to write.
 * @property entityType The type of entity the instruction acts on.
 * @property entity The entity an open instruction opens, or `null` to open the list of [entityType]. An account is logged in to.
 * @property tag The last tag read, or `null` before any is read.
 * @property registrable Whether tags can be registered: the registered codes flag is on.
 * @property register Whether the tag an instruction is written to is registered.
 * @property latitude The latitude, as typed, of the place the tag an instruction is written to is registered with, or empty for none.
 * @property longitude The longitude, as typed, of the place the tag an instruction is written to is registered with, or empty for none.
 * @property registeredCode The registration of [tag], or `null` when it has none.
 * @property registrationMessage Translation key of the message about the registration of the tag that was written or the place it is registered with, or `null` when there is nothing to report.
 * @property creatingTagSecret Whether the tag secret of a login instruction is being created.
 * @property tagSecret The tag secret created for the account a login instruction logs in to, or `null` before it is created and once it is being written.
 * @property tagSecretMessage Translation key of the message telling why the tag secret could not be created, or `null` when there is nothing to report.
 */
data class NfcScreenState(
    val writable: Boolean = false,
    val loginWritable: Boolean = false,
    val tab: NfcTab = NfcTab.READ,
    val mode: NfcWriteMode = NfcWriteMode.INSTRUCTION,
    val format: NfcRecord.Raw.Format = NfcRecord.Raw.Format.URI,
    val type: String = "",
    val content: String = "",
    val kind: NfcRecordKind = NfcRecordKind.OPEN,
    val entityType: EntityType = EntityType.ACCOUNT,
    val entity: Link? = null,
    val tag: NfcTag? = null,
    val registrable: Boolean = false,
    val register: Boolean = false,
    val latitude: String = "",
    val longitude: String = "",
    val registeredCode: RegisteredCode? = null,
    val registrationMessage: String? = null,
    val creatingTagSecret: Boolean = false,
    val tagSecret: String? = null,
    val tagSecretMessage: String? = null,
) {
    /** Whether the instruction to write logs in to an account: an open of an account, whose record takes a tag secret created when writing. */
    val login: Boolean
        get() = mode == NfcWriteMode.INSTRUCTION && kind == NfcRecordKind.OPEN && entityType == EntityType.ACCOUNT && entity != null

    /** The types of entity an instruction of [kind] can act on, in the order they are offered. */
    val entityTypes: List<EntityType>
        get() = if (kind == NfcRecordKind.OPEN) openEntityTypes else createEntityTypes

    /** Whether an entity can be picked: for an open instruction, and of an account only while [loginWritable]. */
    val entityPickable: Boolean
        get() = kind == NfcRecordKind.OPEN && (entityType != EntityType.ACCOUNT || loginWritable)

    /** Whether the registration of [tag] can be removed: by a user who can write tags, and who can also write a login instruction when the registration logs in to an account. */
    val registrationRemovable: Boolean
        get() = when (registeredCode?.login) {
            null -> false
            true -> loginWritable
            false -> writable
        }

    /** Whether [latitude] is invalid: not a number within ±90, or missing while [longitude] is set. */
    val latitudeError: Boolean
        get() = !latitude.isCoordinate(limit = 90.0) || (latitude.isBlank() && longitude.isNotBlank())

    /** Whether [longitude] is invalid: not a number within ±180, or missing while [latitude] is set. */
    val longitudeError: Boolean
        get() = !longitude.isCoordinate(limit = 180.0) || (longitude.isBlank() && latitude.isNotBlank())

    /** Whether a tag can be written: never while the place of a tag to register is invalid, a login while no tag secret is being created, any other instruction once it has a record, a custom record only while valid. */
    val writeReady: Boolean
        get() = when {
            mode == NfcWriteMode.INSTRUCTION && registrable && register && (latitudeError || longitudeError) -> false
            login -> !creatingTagSecret
            else -> when (val record = record) {
                null -> false
                is NfcRecord.Raw -> record.valid
                else -> true
            }
        }

    /**
     * The record to write.
     * Custom, an open of [entityType] and [entity], a login to [entity] with [tagSecret] when it is an account, or a create of [entityType].
     * `null` for a login without [tagSecret].
     */
    val record: NfcRecord?
        get() = when {
            mode == NfcWriteMode.CUSTOM && format == NfcRecord.Raw.Format.URI -> NfcRecord.Raw.uri(address = content)
            mode == NfcWriteMode.CUSTOM -> NfcRecord.Raw(
                format = format,
                mimeType = if (format == NfcRecord.Raw.Format.MIME) type.trim() else "",
                content = content
            )

            login -> entity?.let { entity -> tagSecret?.let { NfcRecord.Login(userUuid = entity.uuid, secret = it) } }
            kind == NfcRecordKind.OPEN -> NfcRecord.Open(entityType = entityType, entityUuid = entity?.uuid)
            else -> NfcRecord.Upsert(entityType = entityType)
        }

    /**
     * Checks whether this text is empty or a number within ±[limit].
     *
     * @param limit The largest absolute value allowed.
     * @return `true` if the text is blank or a valid coordinate.
     */
    private fun String.isCoordinate(limit: Double): Boolean = isBlank() || toDoubleOrNull()?.let { it in -limit..limit } == true

    /**
     * Returns a string representation of the state with the tag secret masked.
     *
     * @return A sanitized string excluding the raw tag secret value.
     */
    override fun toString(): String =
        "NfcScreenState(" +
                "writable=$writable, " +
                "loginWritable=$loginWritable, " +
                "tab=$tab, " +
                "mode=$mode, " +
                "format=$format, " +
                "type=$type, " +
                "content=$content, " +
                "kind=$kind, " +
                "entityType=$entityType, " +
                "entity=$entity, " +
                "tag=$tag, " +
                "registrable=$registrable, " +
                "register=$register, " +
                "latitude=$latitude, " +
                "longitude=$longitude, " +
                "registeredCode=$registeredCode, " +
                "registrationMessage=$registrationMessage, " +
                "creatingTagSecret=$creatingTagSecret, " +
                "tagSecret=${tagSecret?.let { "********" }}, " +
                "tagSecretMessage=$tagSecretMessage" +
                ")"

    companion object {
        /** The types of entity an open instruction can act on. */
        private val openEntityTypes: List<EntityType> = listOf(
            EntityType.ACCOUNT,
            EntityType.USER,
            EntityType.TIME_PUNCH,
            EntityType.BUILDING,
            EntityType.EQUIPMENT,
            EntityType.MATERIAL,
            EntityType.TASK,
            EntityType.DEVICE_LOCATION,
        )

        /** The types of entity a create instruction can act on. */
        private val createEntityTypes: List<EntityType> = listOf(
            EntityType.TIME_PUNCH,
            EntityType.DEVICE_LOCATION,
        )
    }
}
