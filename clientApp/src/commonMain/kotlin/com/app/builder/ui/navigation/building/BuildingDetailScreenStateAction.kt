package com.app.builder.ui.navigation.building

import kotlin.uuid.Uuid
import kotlinx.collections.immutable.ImmutableList
import kotlinx.collections.immutable.persistentListOf
import com.app.builder.domain.Building
import com.app.builder.ui.component.link.Link
import com.app.builder.ui.component.link.LinkPermissions
import com.app.builder.ui.feature.building.BuildingItem

/** Actions supported by the Building Detail Screen. */
sealed interface BuildingDetailScreenAction {
    /**
     * Updates the building's name.
     *
     * @param name The new name value.
     */
    data class ChangeName(val name: String): BuildingDetailScreenAction
    /**
     * Updates the building's description.
     *
     * @param description The new description value.
     */
    data class ChangeDescription(val description: String): BuildingDetailScreenAction
    /**
     * Updates the building's address.
     *
     * @param address The new address value.
     */
    data class ChangeAddress(val address: String): BuildingDetailScreenAction
    /**
     * Updates the typed latitude.
     *
     * @param latitude The new latitude text.
     */
    data class ChangeLatitude(val latitude: String): BuildingDetailScreenAction
    /**
     * Updates the typed longitude.
     *
     * @param longitude The new longitude text.
     */
    data class ChangeLongitude(val longitude: String): BuildingDetailScreenAction
    /** Fills both coordinates with the last known location of this device. */
    data object UseLocation: BuildingDetailScreenAction
    /** Reports that the location permission was denied. */
    data object LocationPermissionDenied: BuildingDetailScreenAction
    /** Dismisses the message currently shown to the user. */
    data object DismissMessage: BuildingDetailScreenAction
    /**
     * Sets the equipments linked to the edited building.
     *
     * @param equipments The equipments to link.
     */
    data class SetEquipments(val equipments: ImmutableList<Link>): BuildingDetailScreenAction
    /**
     * Unlinks an equipment from the edited building.
     *
     * @param equipmentUuid The unique identifier of the equipment.
     */
    data class RemoveEquipment(val equipmentUuid: Uuid): BuildingDetailScreenAction
    /**
     * Sets the materials linked to the edited building, keeping the quantities already typed and starting the others at one.
     *
     * @param materials The materials to link.
     */
    data class SetMaterials(val materials: ImmutableList<Link>): BuildingDetailScreenAction
    /**
     * Unlinks a material from the edited building.
     *
     * @param materialUuid The unique identifier of the material.
     */
    data class RemoveMaterial(val materialUuid: Uuid): BuildingDetailScreenAction
    /**
     * Updates the typed quantity of a material stored in the edited building.
     *
     * @param materialUuid The unique identifier of the material.
     * @param quantity The new quantity text.
     */
    data class ChangeMaterialQuantity(val materialUuid: Uuid, val quantity: String): BuildingDetailScreenAction
    /**
     * Sets the users linked to the edited building.
     *
     * @param users The users to link.
     */
    data class SetUsers(val users: ImmutableList<Link>): BuildingDetailScreenAction
    /**
     * Unlinks a user from the edited building.
     *
     * @param userUuid The unique identifier of the user.
     */
    data class RemoveUser(val userUuid: Uuid): BuildingDetailScreenAction
    /** Start editing the current building. */
    data object Edit: BuildingDetailScreenAction
    /** Save the edited building and stop editing it. */
    data object Save: BuildingDetailScreenAction
    /** Discard the edits, then reload the stored building and stop editing it, or leave the screen when the building is new. */
    data object Cancel: BuildingDetailScreenAction
    /** Delete the current building. */
    data object Delete: BuildingDetailScreenAction
    /** Restore the current deleted building. */
    data object Restore: BuildingDetailScreenAction
}

/**
 * State of the Building Detail Screen.
 *
 * @property item Building being viewed or edited, with its coordinates as typed, or `null` while it's still loading.
 * @property storedBuilding The building as stored, or `null` while it's new or still loading.
 * @property editing Whether the building is being edited, which stops it from following the stored building.
 * @property new Whether the building is new and not stored yet.
 * @property equipments The equipments linked to the building, including the edits that are not saved yet.
 * @property storedEquipments The equipments linked to the building as stored.
 * @property materials The materials linked to the building with their quantities as typed, including the edits that are not saved yet.
 * @property storedMaterials The materials linked to the building with their quantities, as stored.
 * @property users The users linked to the building, including the edits that are not saved yet.
 * @property storedUsers The users linked to the building as stored.
 * @property writable Whether the current user can edit, delete and restore the building.
 * @property equipmentLinks What the current user can do with the links to the equipments of the building.
 * @property materialLinks What the current user can do with the links to the materials of the building.
 * @property userLinks What the current user can do with the links to the users of the building.
 * @property message Translation key of the message shown to the user, or `null` when there is nothing to report.
 */
data class BuildingDetailScreenState(
    val item: BuildingItem? = null,
    val storedBuilding: Building? = null,
    val editing: Boolean = false,
    val new: Boolean = false,
    val equipments: ImmutableList<Link> = persistentListOf(),
    val storedEquipments: ImmutableList<Link> = persistentListOf(),
    val materials: ImmutableList<Link> = persistentListOf(),
    val storedMaterials: ImmutableList<Link> = persistentListOf(),
    val users: ImmutableList<Link> = persistentListOf(),
    val storedUsers: ImmutableList<Link> = persistentListOf(),
    val writable: Boolean = false,
    val equipmentLinks: LinkPermissions = LinkPermissions(),
    val materialLinks: LinkPermissions = LinkPermissions(),
    val userLinks: LinkPermissions = LinkPermissions(),
    val message: String? = null,
) {
    /** Whether the typed latitude of [item] is not a number within ±90, or is missing while its typed longitude is set. */
    val latitudeError: Boolean
        get() {
            val latitude = item?.latitude.orEmpty()
            return !latitude.isCoordinate(limit = 90.0) || (latitude.isBlank() && item?.longitude.orEmpty().isNotBlank())
        }

    /** Whether the typed longitude of [item] is not a number within ±180, or is missing while its typed latitude is set. */
    val longitudeError: Boolean
        get() {
            val longitude = item?.longitude.orEmpty()
            return !longitude.isCoordinate(limit = 180.0) || (longitude.isBlank() && item?.latitude.orEmpty().isNotBlank())
        }
}

/**
 * Checks whether this text is empty or a number within ±[limit].
 *
 * @param limit The largest absolute value allowed.
 * @return `true` if the text is blank or a valid coordinate.
 */
private fun String.isCoordinate(limit: Double): Boolean = isBlank() || toDoubleOrNull()?.let { it in -limit..limit } == true
