package com.app.builder.ui.navigation.nfc

import com.app.builder.core.nfc.NfcRecord
import com.app.builder.core.nfc.NfcTag
import com.app.builder.domain.EntityType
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
     * Changes the kind of instruction to write, clearing the picked entity when the new kind takes none.
     *
     * @param kind The kind of instruction to write.
     */
    data class ChangeKind(val kind: NfcRecordKind): NfcScreenAction
    /**
     * Changes the type of entity the instruction acts on, clearing the picked entity.
     *
     * @param entityType The type of entity, ignored unless it is one of [NfcScreenState.entityTypes].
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
    UPSERT(translationKey = "nfc_record_upsert")
}

/**
 * State for the NFC screen.
 *
 * @property writable Whether the current user can write NFC tags.
 * @property tab The selected tab.
 * @property mode What is written to a tag.
 * @property format The format of the custom record to write.
 * @property type The mime type of the custom record to write, used by a [NfcRecord.Raw.Format.MIME] record.
 * @property content The content of the custom record to write.
 * @property kind The kind of instruction to write.
 * @property entityType The type of entity the instruction acts on.
 * @property entity The entity an open instruction opens, or `null` to open the list of [entityType].
 * @property tag The last tag read, or `null` before any is read.
 */
data class NfcScreenState(
    val writable: Boolean = false,
    val tab: NfcTab = NfcTab.READ,
    val mode: NfcWriteMode = NfcWriteMode.INSTRUCTION,
    val format: NfcRecord.Raw.Format = NfcRecord.Raw.Format.URI,
    val type: String = "",
    val content: String = "",
    val kind: NfcRecordKind = NfcRecordKind.OPEN,
    val entityType: EntityType = EntityType.TASK,
    val entity: Link? = null,
    val tag: NfcTag? = null,
) {
    /** Whether [kind] is [NfcRecordKind.OPEN], the kind that takes an entity. */
    val entityPickable: Boolean
        get() = kind == NfcRecordKind.OPEN

    /** Whether [record] can be written: always for an instruction, only while valid for a custom record. */
    val writeReady: Boolean
        get() = (record as? NfcRecord.Raw)?.valid ?: true

    /**
     * The record to write. In [NfcWriteMode.CUSTOM], the custom record of [format] and [content], with the trimmed [type] for a [NfcRecord.Raw.Format.MIME] record.
     * Otherwise, an open of [entityType] and [entity], or a 'create' of [entityType].
     */
    val record: NfcRecord
        get() = when {
            mode == NfcWriteMode.CUSTOM -> NfcRecord.Raw(
                format = format,
                mimeType = if (format == NfcRecord.Raw.Format.MIME) type.trim() else "",
                content = content
            )

            kind == NfcRecordKind.OPEN -> NfcRecord.Open(entityType = entityType, entityUuid = entity?.uuid)
            else -> NfcRecord.Upsert(entityType = entityType)
        }

    companion object {
        /** The types of entity an instruction can act on. */
        val entityTypes: List<EntityType> = listOf(
            EntityType.TASK,
            EntityType.TIME_PUNCH,
            EntityType.BUILDING,
            EntityType.EQUIPMENT,
            EntityType.MATERIAL,
            EntityType.USER,
        )
    }
}
