package com.app.builder.ui.navigation.equipment

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.ImmutableSet
import kotlinx.collections.immutable.persistentListOf
import kotlinx.collections.immutable.persistentSetOf
import kotlinx.collections.immutable.toPersistentList
import com.app.builder.domain.equipment.Equipment
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPermissions
import com.app.builder.ui.feature.equipment.EquipmentItem

/** Actions supported by the Equipment Detail Screen. */
sealed interface EquipmentDetailScreenAction {
    /**
     * Updates the equipment's name.
     *
     * @param name The new name value.
     */
    data class ChangeName(val name: String): EquipmentDetailScreenAction
    /**
     * Updates the equipment's description.
     *
     * @param description The new description value.
     */
    data class ChangeDescription(val description: String): EquipmentDetailScreenAction
    /**
     * Updates the equipment's status.
     *
     * @param status The new status value.
     */
    data class ChangeStatus(val status: Equipment.Status): EquipmentDetailScreenAction
    /**
     * Unlinks a building from the edited equipment.
     *
     * @param buildingUuid The unique identifier of the building.
     */
    data class RemoveBuilding(val buildingUuid: Uuid): EquipmentDetailScreenAction
    /**
     * Sets the buildings linked to the edited equipment.
     *
     * @param buildings The buildings to link.
     */
    data class SetBuildings(val buildings: ImmutableList<Link>): EquipmentDetailScreenAction
    /**
     * Unlinks a user from the edited equipment.
     *
     * @param userUuid The unique identifier of the user.
     */
    data class RemoveUser(val userUuid: Uuid): EquipmentDetailScreenAction
    /**
     * Sets the users linked to the edited equipment.
     *
     * @param users The users to link.
     */
    data class SetUsers(val users: ImmutableList<Link>): EquipmentDetailScreenAction
    /** Start editing the current equipment. */
    data object Edit: EquipmentDetailScreenAction
    /** Save the edited equipment and stop editing it. */
    data object Save: EquipmentDetailScreenAction
    /** Discard the edits, then reload the stored equipment and stop editing it, or leave the screen when the equipment is new. */
    data object Cancel: EquipmentDetailScreenAction
    /** Delete the current equipment. */
    data object Delete: EquipmentDetailScreenAction
    /** Restore the current deleted equipment. */
    data object Restore: EquipmentDetailScreenAction
}

/**
 * State of the Equipment Detail Screen.
 *
 * @property item Equipment being viewed or edited, or `null` while it's still loading.
 * @property storedEquipment The equipment as stored, or `null` while it's new or still loading.
 * @property editing Whether the equipment is being edited, which stops it from following the stored equipment.
 * @property new Whether the equipment is new and not stored yet.
 * @property statuses Every equipment status, in selection order.
 * @property linkableBuildingUuids The unique identifiers of the buildings the current user can link and unlink.
 * @property buildings The buildings linked to the equipment, including the edits that are not saved yet.
 * @property storedBuildings The buildings linked to the equipment as stored.
 * @property users The users linked to the equipment, including the edits that are not saved yet.
 * @property storedUsers The users linked to the equipment as stored.
 * @property writable Whether the current user can save the equipment: create it when it is new, and edit it otherwise.
 * @property mine Whether the equipment is linked to the current user.
 * @property buildingLinks What the current user can do with the links to the buildings of the equipment.
 * @property userLinks What the current user can do with the links to the users of the equipment.
 */
data class EquipmentDetailScreenState(
    val item: EquipmentItem? = null,
    val storedEquipment: Equipment? = null,
    val editing: Boolean = false,
    val new: Boolean = false,
    val statuses: ImmutableList<Equipment.Status> = Equipment.Status.entries.toPersistentList(),
    val linkableBuildingUuids: ImmutableSet<Uuid> = persistentSetOf(),
    val buildings: ImmutableList<Link> = persistentListOf(),
    val storedBuildings: ImmutableList<Link> = persistentListOf(),
    val users: ImmutableList<Link> = persistentListOf(),
    val storedUsers: ImmutableList<Link> = persistentListOf(),
    val writable: Boolean = false,
    val mine: Boolean = false,
    val buildingLinks: LinkPermissions = LinkPermissions(),
    val userLinks: LinkPermissions = LinkPermissions(),
)
