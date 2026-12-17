package com.app.builder.ui.navigation.nfc

import androidx.compose.runtime.Composable
import com.app.builder.core.nfc.NfcContent
import com.app.builder.core.nfc.NfcRecord
import com.app.builder.core.nfc.NfcTag
import com.app.builder.domain.EntityType
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.getTranslation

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
     * @param kind The kind of instruction to write, ignored unless it is one of [NfcScreenState.kinds].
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
    /** Creates a new tag secret for the account a login instruction logs in to, which [NfcScreenState.record] then carries. The tag holding the previous secret stops working. */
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
    /** Opens the list of an entity type, or one entity of it. */
    OPEN(translationKey = "nfc_record_open"),
    /** Creates a new entity of an entity type. */
    UPSERT(translationKey = "nfc_record_upsert"),
    /** Logs in to an account. */
    LOGIN(translationKey = "nfc_record_login")
}

/**
 * State for the NFC screen.
 *
 * @property writable Whether the current user can write NFC tags.
 * @property loginWritable Whether the current user can write login instructions: it can write NFC tags and has the account write permission, which creating the tag of an account takes.
 * @property tab The selected tab.
 * @property mode What is written to a tag.
 * @property format The format of the custom record to write.
 * @property type The mime type of the custom record to write, used by a [NfcRecord.Raw.Format.MIME] record.
 * @property content The content of the custom record to write.
 * @property kind The kind of instruction to write.
 * @property entityType The type of entity the instruction acts on.
 * @property entity The entity an open instruction opens, or `null` to open the list of [entityType]; the account a login instruction logs in to, required to write it.
 * @property tag The last tag read, or `null` before any is read.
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
    val entityType: EntityType = EntityType.TASK,
    val entity: Link? = null,
    val tag: NfcTag? = null,
    val creatingTagSecret: Boolean = false,
    val tagSecret: String? = null,
    val tagSecretMessage: String? = null,
) {
    /** Whether the instruction to write is a login, whose record takes a tag secret created when writing. */
    val login: Boolean
        get() = mode == NfcWriteMode.INSTRUCTION && kind == NfcRecordKind.LOGIN

    /** The kinds of instruction the current user can write: every kind, without [NfcRecordKind.LOGIN] unless [loginWritable]. */
    val kinds: List<NfcRecordKind>
        get() = NfcRecordKind.entries.filter { it != NfcRecordKind.LOGIN || loginWritable }

    /** The types of entity an instruction of [kind] can act on: only accounts for [NfcRecordKind.LOGIN]. */
    val entityTypes: List<EntityType>
        get() = if (kind == NfcRecordKind.LOGIN) listOf(EntityType.ACCOUNT) else instructionEntityTypes

    /** Whether [kind] takes an entity: [NfcRecordKind.OPEN] and [NfcRecordKind.LOGIN]. */
    val entityPickable: Boolean
        get() = kind == NfcRecordKind.OPEN || kind == NfcRecordKind.LOGIN

    /** Whether a tag can be written: a login once it has an [entity] and no tag secret is being created, any other instruction once it has a record, a custom record only while valid. */
    val writeReady: Boolean
        get() = when {
            login -> entity != null && !creatingTagSecret
            else -> when (val record = record) {
                null -> false
                is NfcRecord.Raw -> record.valid
                else -> true
            }
        }

    /**
     * The record to write.
     * Custom, an open of [entityType] and [entity], a login to [entity] with [tagSecret], or a create of [entityType].
     * `null` for a login without [entity] or [tagSecret].
     */
    val record: NfcRecord?
        get() = when {
            mode == NfcWriteMode.CUSTOM && format == NfcRecord.Raw.Format.URI -> NfcRecord.Raw.uri(address = content)
            mode == NfcWriteMode.CUSTOM -> NfcRecord.Raw(
                format = format,
                mimeType = if (format == NfcRecord.Raw.Format.MIME) type.trim() else "",
                content = content
            )

            kind == NfcRecordKind.OPEN -> NfcRecord.Open(entityType = entityType, entityUuid = entity?.uuid)
            kind == NfcRecordKind.LOGIN -> entity?.let { entity -> tagSecret?.let { NfcRecord.Login(userUuid = entity.uuid, secret = it) } }
            else -> NfcRecord.Upsert(entityType = entityType)
        }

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
                "creatingTagSecret=$creatingTagSecret, " +
                "tagSecret=${tagSecret?.let { "********" }}, " +
                "tagSecretMessage=$tagSecretMessage" +
                ")"

    companion object {
        /** The types of entity an open or a create instruction can act on. */
        private val instructionEntityTypes: List<EntityType> = listOf(
            EntityType.TASK,
            EntityType.TIME_PUNCH,
            EntityType.BUILDING,
            EntityType.EQUIPMENT,
            EntityType.MATERIAL,
            EntityType.USER,
        )
    }
}

/** The translation key of the content's type for a text or a URI record, the type of the record otherwise. */
internal val NfcContent.translationKey: String
    get() = when (type) {
        "text" -> "nfc_tag_content_text"
        "uri" -> "nfc_tag_content_uri"
        else -> type
    }

/** The translation key of the format's label. */
internal val NfcRecord.Raw.Format.translationKey: String
    get() = "nfc_tag_content_${name.lowercase()}"

/** The translation key of the entity type's label. */
internal val EntityType.translationKey: String
    get() = "nfc_entity_type_${name.lowercase()}"

/**
 * Describes what the records of this tag do, one line per record this app recognizes, followed by a line for the records it does not recognize.
 *
 * @return The description, or an empty string for a tag without records.
 */
@Composable
internal fun NfcTag.description(): String {
    val recognized = records.map { record ->
        when (record) {
            is NfcRecord.Open -> getTranslation(
                key = if (record.entityUuid == null) "nfc_tag_action_open_list" else "nfc_tag_action_open",
                args = arrayOf(getTranslation(key = record.entityType.translationKey))
            )

            is NfcRecord.Login -> getTranslation(key = "nfc_tag_action_login")
            is NfcRecord.Upsert -> getTranslation(key = "nfc_tag_action_upsert", args = arrayOf(getTranslation(key = record.entityType.translationKey)))

            is NfcRecord.Raw -> when (record.format) {
                NfcRecord.Raw.Format.URI -> getTranslation(key = "nfc_tag_action_uri")
                NfcRecord.Raw.Format.TEXT -> getTranslation(key = "nfc_tag_action_text")
                NfcRecord.Raw.Format.MIME -> getTranslation(key = "nfc_tag_action_mime", args = arrayOf(record.mimeType))
            }
        }
    }
    val unrecognized = if (contents.size > records.size) listOf(getTranslation(key = "nfc_tag_action_unknown")) else emptyList()
    return (recognized + unrecognized).joinToString(separator = "\n")
}
