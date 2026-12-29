package com.app.builder.domain.usecase.tombstone

import kotlin.time.Instant
import com.app.builder.core.config.ServerConfigs
import com.app.builder.domain.usecase.Outcome

/** Defines the business workflows for purging deleted rows of the synced entities. */
interface TombstoneUseCases {

    /**
     * Deletes every row of the synced entities whose `deletedAt` is set and whose `receivedAt` is before [before].
     * A purged user takes its account, sessions, device tokens, connections, tickets, notifications and notification preferences with it.
     * A purged file takes its content with it. A file whose content could not be deleted is kept for the next purge.
     *
     * @param before The `receivedAt` before which deleted rows are purged.
     * @return [Outcome.Success] with the number of purged entity rows, or [Outcome.Error] when the operation failed.
     */
    suspend fun purgeTombstones(before: Instant): Outcome<Int>

    /** Purges the deleted rows whose `receivedAt` is older than [ServerConfigs.tombstoneRetention], every [ServerConfigs.tombstonePurgeInterval]. Never returns. */
    suspend fun purgePeriodically()
}
