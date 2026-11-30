package com.app.builder.ui.navigation.nfc

import com.app.builder.core.nfc.NfcRecord
import com.app.builder.core.nfc.NfcTag
import com.app.builder.domain.EntityType
import com.app.builder.ui.component.link.Link

/** Actions that can be dispatched to the NFC screen store. */
sealed interface NfcScreenAction {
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
 * The kinds of [NfcRecord] that can be written to a tag.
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
 * @property kind The kind of instruction to write.
 * @property entityType The type of entity the instruction acts on.
 * @property entity The entity an open instruction opens, or `null` to open the list of [entityType].
 * @property tag The last tag read, or `null` before any is read.
 */
data class NfcScreenState(
    val writable: Boolean = false,
    val kind: NfcRecordKind = NfcRecordKind.OPEN,
    val entityType: EntityType = EntityType.TASK,
    val entity: Link? = null,
    val tag: NfcTag? = null,
) {
    /** Whether [kind] is [NfcRecordKind.OPEN], the kind that takes an entity. */
    val entityPickable: Boolean
        get() = kind == NfcRecordKind.OPEN

    /** The instruction to write: an open of [entityType] and [entity], or a create of [entityType]. */
    val record: NfcRecord
        get() = when (kind) {
            NfcRecordKind.OPEN -> NfcRecord.Open(entityType = entityType, entityUuid = entity?.uuid)
            NfcRecordKind.UPSERT -> NfcRecord.Upsert(entityType = entityType)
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
