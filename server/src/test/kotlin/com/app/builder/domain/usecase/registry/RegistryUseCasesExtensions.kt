package com.app.builder.domain.usecase.registry

import kotlin.time.Instant
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.domain.registry.Registry
import com.app.builder.test.successData

/**
 * Gets every recorded registry.
 *
 * @receiver The registry use cases to read them from.
 * @return The list of [Registry].
 */
internal suspend fun RegistryUseCases.getAllRegistries(): List<Registry> =
    getRegistries(userUuid = null, lastSyncUtc = Instant.UNIX_EPOCH, cursorUtc = null, cursorUuid = null, pageSize = Int.MAX_VALUE).successData()
