package com.app.builder.domain.usecase.ticket

import kotlin.test.Test
import kotlin.test.assertEquals
import org.jetbrains.exposed.v1.r2dbc.selectAll
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.security.uuid
import com.app.builder.data.database.reset
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.database.table.TicketTable
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.successData

class TicketUseCasesTest: TestCase() {

    /** Verifies that a created ticket can be consumed exactly once and rejects unknown tickets. */
    @Test
    fun createAndConsumeSingleUseTicket() = runServerTest {
        val ticketUseCases = dependency.get()
            .useCases
            .ticketUseCases

        val ticketUuid = ticketUseCases.createTicket(userUuid = FakeData.adminUser.uuid).successData()

        assertEquals(expected = Outcome.Rejected, actual = ticketUseCases.consumeTicket(ticketUuid = uuid()))
        assertEquals(expected = Outcome.Success(data = FakeData.adminUser.uuid), actual = ticketUseCases.consumeTicket(ticketUuid = ticketUuid))
        assertEquals(expected = Outcome.Rejected, actual = ticketUseCases.consumeTicket(ticketUuid = ticketUuid))
    }

    /** Verifies that an expired ticket cannot be consumed. */
    @Test
    fun expiredTicketIsRejected() = runServerTest {
        ServerConfigs.set { it.copy(ticketTtl = -1_000L) }
        val ticketUseCases = dependency.get()
            .useCases
            .ticketUseCases

        val ticketUuid = ticketUseCases.createTicket(userUuid = FakeData.adminUser.uuid).successData()
        assertEquals(expected = Outcome.Rejected, actual = ticketUseCases.consumeTicket(ticketUuid = ticketUuid))
    }

    /** Verifies that creating a new ticket purges any previously expired tickets. */
    @Test
    fun createTicketPurgesExpiredTickets() = runServerTest {
        val ticketUseCases = dependency.get()
            .useCases
            .ticketUseCases
        val database = database.get()

        ServerConfigs.set { it.copy(ticketTtl = -1_000L) }
        val expiredTicketUuid = ticketUseCases.createTicket(userUuid = FakeData.adminUser.uuid).successData()
        assertEquals(expected = 1L, actual = database.safeTransaction { TicketTable.selectAll().count() }.getOrThrow())

        ServerConfigs.set { it.copy(ticketTtl = 30_000L) }
        ticketUseCases.createTicket(userUuid = FakeData.adminUser.uuid).successData()

        assertEquals(expected = 1L, actual = database.safeTransaction { TicketTable.selectAll().count() }.getOrThrow())
        assertEquals(expected = Outcome.Rejected, actual = ticketUseCases.consumeTicket(ticketUuid = expiredTicketUuid))
    }

    /** Verifies that when the database fails, creating and consuming a ticket report [Outcome.Error] rather than a refused ticket. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val ticketUseCases = dependency.get()
            .useCases
            .ticketUseCases
        database.get().reset()

        listOf(
            "createTicket" to ticketUseCases.createTicket(userUuid = FakeData.adminUser.uuid),
            "consumeTicket" to ticketUseCases.consumeTicket(ticketUuid = uuid())
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }
}
