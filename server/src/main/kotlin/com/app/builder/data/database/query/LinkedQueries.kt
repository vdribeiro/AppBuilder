package com.app.builder.data.database.query

import kotlin.uuid.Uuid
import org.jetbrains.exposed.v1.core.and
import org.jetbrains.exposed.v1.core.eq
import org.jetbrains.exposed.v1.core.isNull
import org.jetbrains.exposed.v1.r2dbc.Query
import org.jetbrains.exposed.v1.r2dbc.select
import com.app.builder.data.database.table.BuildingUserTable
import com.app.builder.data.database.table.EquipmentUserTable

/**
 * Selects the unique identifiers of the buildings linked to a user by a link that is not deleted. Must run inside a transaction.
 *
 * @receiver The table to select from.
 * @param userUuid The unique identifier of the user.
 * @return The query selecting the unique identifiers.
 */
fun BuildingUserTable.buildingsOf(userUuid: Uuid): Query = select(buildingUuid).where { (this@buildingsOf.userUuid eq userUuid) and deletedAt.isNull() }

/**
 * Selects the unique identifiers of the equipments linked to a user by a link that is not deleted. Must run inside a transaction.
 *
 * @receiver The table to select from.
 * @param userUuid The unique identifier of the user.
 * @return The query selecting the unique identifiers.
 */
fun EquipmentUserTable.equipmentsOf(userUuid: Uuid): Query = select(equipmentUuid).where { (this@equipmentsOf.userUuid eq userUuid) and deletedAt.isNull() }
