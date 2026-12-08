package com.app.builder.domain.usecase.config

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlinx.coroutines.launch
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.data.database.reset
import com.app.builder.data.database.table.ConfigTable
import com.app.builder.data.signal.InstanceSignal
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.TestCase

class ConfigUseCasesTest: TestCase() {

    /** Verifies that loading configs populates the client and server flags and configs. */
    @Test
    fun load() = runServerTest {
        val configUseCases = dependency.get()
            .useCases
            .configUseCases

        val clientFlags = ClientFlags.value
        val clientConfigs = ClientConfigs.value
        val serverFlags = ServerFlags.value
        val serverConfigs = ServerConfigs.value

        configUseCases.load()

        assertEquals(expected = clientFlags, actual = ClientFlags.value)
        assertEquals(expected = clientConfigs, actual = ClientConfigs.value)
        assertEquals(expected = serverFlags, actual = ServerFlags.value)
        assertEquals(expected = serverConfigs, actual = ServerConfigs.value)
    }

    /** Verifies that updating configs and flags persists the new values and reflects them after load. */
    @Test
    fun updateAndLoad() = runServerTest {
        val configUseCases = dependency.get()
            .useCases
            .configUseCases

        val clientFlags = ClientFlags.value.copy(scheduler = !ClientFlags.value.scheduler)
        val clientConfigs = ClientConfigs.value.copy(clockDriftTolerance = 1234L)
        val serverFlags = ServerFlags.value.copy(broadcastStream = !ServerFlags.value.broadcastStream)
        val serverConfigs = ServerConfigs.value.copy(accessTokenValidity = 4321L)

        assertEquals(expected = Outcome.Success(data = Unit), actual = configUseCases.updateClientFeatureFlags(flags = clientFlags))
        assertEquals(expected = Outcome.Success(data = Unit), actual = configUseCases.updateClientConfigs(configs = clientConfigs))
        assertEquals(expected = Outcome.Success(data = Unit), actual = configUseCases.updateServerFeatureFlags(flags = serverFlags))
        assertEquals(expected = Outcome.Success(data = Unit), actual = configUseCases.updateServerConfigs(configs = serverConfigs))

        ClientFlags.reset()
        ClientConfigs.reset()
        ServerFlags.reset()
        ServerConfigs.reset()

        configUseCases.load()

        assertEquals(expected = clientFlags, actual = ClientFlags.value)
        assertEquals(expected = clientConfigs, actual = ClientConfigs.value)
        assertEquals(expected = serverFlags, actual = ServerFlags.value)
        assertEquals(expected = serverConfigs, actual = ServerConfigs.value)
    }

    /** Verifies that when the database fails, its updates report [Outcome.Error] rather than a refused write. */
    @Test
    fun databaseFailureIsAnError() = runServerTest {
        val configUseCases = dependency.get()
            .useCases
            .configUseCases
        database.get().reset()

        listOf(
            "updateClientFeatureFlags" to configUseCases.updateClientFeatureFlags(flags = ClientFlags.value),
            "updateClientConfigs" to configUseCases.updateClientConfigs(configs = ClientConfigs.value),
            "updateServerFeatureFlags" to configUseCases.updateServerFeatureFlags(flags = ServerFlags.value),
            "updateServerConfigs" to configUseCases.updateServerConfigs(configs = ServerConfigs.value)
        ).forEach { [name, outcome] -> assertEquals(expected = Outcome.Error, actual = outcome, message = name) }
    }

    /** Verifies that a signaled update restores the persisted record while observing. */
    @Test
    fun observeRestoresSignaledUpdates() = runServerTest {
        val configUseCases = dependency.get().useCases.configUseCases
        val serverFlags = ServerFlags.value.copy(broadcastStream = !ServerFlags.value.broadcastStream)
        assertEquals(expected = Outcome.Success(data = Unit), actual = configUseCases.updateServerFeatureFlags(flags = serverFlags))
        ServerFlags.reset()

        coroutineScope {
            val job = launch { configUseCases.observe() }
            awaitUntil { instanceSignal.subscriptions.value > 0 }
            instanceSignal.notify(channel = ConfigGateway.CHANNEL, payload = ConfigTable.Key.SERVER_FLAG.name)

            awaitUntil { ServerFlags.value == serverFlags }
            job.cancelAndJoin()
        }
    }

    /** Verifies that loading the configs when the database fails keeps the current values. */
    @Test
    fun loadKeepsTheCurrentValuesWhenTheDatabaseFails() = runServerTest {
        val configUseCases = dependency.get()
            .useCases
            .configUseCases
        val serverFlags = ServerFlags.value
        database.get().reset()

        configUseCases.load()

        assertEquals(expected = serverFlags, actual = ServerFlags.value)
    }

    /** Verifies that an update persisted but not signaled to the other instances still succeeds. */
    @Test
    fun unsignaledUpdateSucceeds() = runServerTest {
        val configUseCases = ConfigGateway(
            database = database.get(),
            instanceSignal = object: InstanceSignal {
                override suspend fun notify(channel: String, payload: String): Boolean = false
                override fun observe(channel: String): Flow<String> = emptyFlow()
            }
        )

        assertEquals(expected = Outcome.Success(data = Unit), actual = configUseCases.updateServerFeatureFlags(flags = ServerFlags.value))
    }
}
