package com.app.builder.domain.gateway.building

import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.building.Building

/** Defines the business workflows for buildings. */
interface BuildingUseCases {

    /** Enqueues buildings synchronization. */
    suspend fun syncBuildings()

    /**
     * Observes the list of buildings.
     *
     * @return [Flow] emitting the current list of [Building] objects.
     */
    fun observeBuildings(): Flow<List<Building>>

    /**
     * Observes a specific application building by its unique identifier.
     *
     * @param uuid The unique identifier of the building to observe.
     * @return [Flow] emitting the [Building] if found, or null if it does not exist.
     */
    fun observeBuilding(uuid: Uuid): Flow<Building?>

    /**
     * Observes the buildings that the current account can link equipments and materials to.
     * With the link action granted for every building these are all the buildings it can read, with it granted for its own buildings only the ones linked to its user, and without it none.
     *
     * @return A [Flow] that emits the buildings.
     */
    fun observeLinkableBuildings(): Flow<List<Building>>

    /**
     * Observes whether a building is linked to the current user by a link that is not deleted.
     *
     * @param uuid The unique identifier of the building.
     * @return A [Flow] that emits whether the building is linked to the current user.
     */
    fun observeBuildingMine(uuid: Uuid): Flow<Boolean>

    /**
     * Inserts a new building or updates an existing one.
     *
     * @param building The [Building] to be inserted or updated.
     */
    suspend fun upsertBuilding(building: Building)
}
