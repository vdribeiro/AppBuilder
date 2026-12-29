package com.app.builder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.seconds
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import app.cash.sqldelight.db.SqlDriver
import com.app.builder.Application.createDependency
import com.app.builder.Dependency.getUserDependency
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.LazyData
import com.app.builder.core.locale.now
import com.app.builder.data.database.NoOpSqlDriver
import com.app.builder.data.database.createMockSqlDriver
import com.app.builder.data.database.getTableNames
import com.app.builder.data.http.NoOpHttpClientEngine
import com.app.builder.data.http.RequiredUpdate
import com.app.builder.data.http.ServerAddress
import com.app.builder.data.http.createMockHttpEngine
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.gateway.authentication.toAccountSchema
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class ApplicationTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true, scheduler = true, registries = true) }
    }

    /**
     * Starts the [Application] on the test graph, runs [block], and stops it afterwards.
     *
     * @param block The test body, run once the application has initialized.
     */
    private suspend fun withApplication(block: suspend () -> Unit) {
        Application.appGraph = dependency
        try {
            Application.start()
            assertTrue(actual = Application.await(), message = "the application did not initialize")
            block()
        } finally {
            Application.stop()
        }
    }

    /** Logs in as the admin through the admin's use cases. */
    private suspend fun login() {
        dependency.get()
            .getUserDependency(account = FakeData.adminAccount)
            .useCases
            .authenticationUseCases
            .login(credentials = FakeData.adminCredentials)
    }

    /** Verifies that the graph is built on the engines the factories create. */
    @Test
    fun createDependencyUsesTheCreatedEngines() = runUnitTest {
        val sqlDriver = createMockSqlDriver()
        val httpEngine = createMockHttpEngine()

        val graph = createDependency(sqlDriverFactory = { sqlDriver }, httpEngineFactory = { httpEngine })

        assertSame(expected = sqlDriver, actual = graph.sqlDriver)
        assertSame(expected = httpEngine, actual = graph.httpClientEngine)
    }

    /** Verifies that the graph falls back to No-Op engines when the factories fail. */
    @Test
    fun createDependencyFallsBackToNoOpEngines() = runUnitTest {
        val graph = createDependency(
            sqlDriverFactory = { error("no sql driver") },
            httpEngineFactory = { error("no http engine") },
        )

        assertSame(expected = NoOpSqlDriver, actual = graph.sqlDriver)
        assertSame(expected = NoOpHttpClientEngine, actual = graph.httpClientEngine)
    }

    /** Verifies that the cancellation of the calling coroutine is rethrown instead of building the graph on a No-Op sql driver. */
    @Test
    fun createDependencyRethrowsTheCancellationOfTheCaller() = runUnitTest {
        var graph: Dependency.AppGraph? = null

        val job = launch(start = CoroutineStart.UNDISPATCHED) {
            graph = createDependency(sqlDriverFactory = { awaitCancellation() }, httpEngineFactory = { NoOpHttpClientEngine })
        }
        job.cancelAndJoin()

        assertTrue(actual = job.isCancelled)
        assertNull(actual = graph)
    }

    /** Verifies that starting sets the app graph without a user graph, and stopping clears it. */
    @Test
    fun startSetsTheAppGraphAndStopClearsIt() = runUnitTest {
        withApplication {
            assertSame(expected = dependency.get(), actual = Application.dependency.value)
            assertNull(actual = Application.userDependency.value)
        }

        assertNull(actual = Application.dependency.value)
        assertNull(actual = Application.userDependency.value)
    }

    /** Verifies that starting an already started application keeps the running graph. */
    @Test
    fun startingTwiceKeepsTheRunningGraph() = runUnitTest {
        withApplication {
            val graph = Application.dependency.value

            Application.start()

            assertSame(expected = graph, actual = Application.dependency.value)
        }
    }

    /** Verifies that the state is loading while stopped, unauthenticated once started, and authenticated once a user logs in. */
    @Test
    fun stateFollowsTheGraphs() = runUnitTest {
        assertEquals(expected = Application.State.LOADING, actual = Application.state.value)

        withApplication {
            assertEquals(expected = Application.State.UNAUTHENTICATED, actual = Application.state.value)

            login()

            Application.state.first { it == Application.State.AUTHENTICATED }
        }

        assertEquals(expected = Application.State.LOADING, actual = Application.state.value)
    }

    /** Verifies that the state is update required while the server refuses the app version. */
    @Test
    fun stateFollowsTheRequiredUpdate() = runUnitTest {
        withApplication {
            RequiredUpdate.set { RequiredUpdate(link = null) }
            Application.state.first { it == Application.State.UPDATE_REQUIRED }

            RequiredUpdate.reset()
            Application.state.first { it == Application.State.UNAUTHENTICATED }
        }
    }

    /** Verifies that starting on a device with a logged in user goes from loading to authenticated without ever being unauthenticated. */
    @Test
    fun startingWithALoggedInUserIsNeverUnauthenticated() = runUnitTest {
        login()
        val states = mutableListOf<Application.State>()
        val collector = launch(start = CoroutineStart.UNDISPATCHED) { Application.state.collect { states += it } }

        withApplication {
            assertEquals(expected = Application.State.AUTHENTICATED, actual = Application.state.value)
        }
        collector.cancelAndJoin()

        assertFalse(actual = Application.State.UNAUTHENTICATED in states, message = "$states")
    }

    /** Verifies that logging in sets the user graph of that user, and logging out clears it. */
    @Test
    fun userGraphFollowsTheCurrentUser() = runUnitTest {
        withApplication {
            login()
            val userGraph = Application.userDependency.filterNotNull().first()
            assertEquals(expected = FakeData.adminUser.uuid, actual = userGraph.userUuid)

            userGraph.useCases.authenticationUseCases.logout(userUuid = userGraph.userUuid)
            Application.userDependency.first { it == null }
        }
    }

    /** Verifies that the current user is signed out once its stored account is disabled. */
    @Test
    fun disabledAccountSignsTheUserOut() = runUnitTest {
        withApplication {
            login()
            Application.userDependency.filterNotNull().first()

            dependency.get().database.accountQueries.upsertAccount(Account = FakeData.adminAccount.copy(deletedAt = now()).toAccountSchema())
            Application.userDependency.first { it == null }
        }
    }

    /** Verifies that the tasks sync is not requested while the tasks flag is off, and is requested once it turns on. */
    @Test
    fun entitySyncFollowsItsFlag() = runUnitTest {
        withApplication {
            ClientFlags.set { it.copy(tasks = false) }
            login()
            Application.userDependency.filterNotNull().first()
            val jobs = dependency.get().scheduler.observeActiveJobs()
            withContext(context = Dispatchers.Default) {
                withTimeout(timeout = 10.seconds) {
                    val synced = jobs.first { jobs -> jobs.any { it.entityType == EntityType.REGISTRY } }
                    assertTrue(actual = synced.none { it.entityType == EntityType.TASK })

                    ClientFlags.set { it.copy(tasks = true) }
                    jobs.first { jobs -> jobs.any { it.entityType == EntityType.TASK } }
                }
            }
        }
    }

    /** Verifies that the tasks sync is not requested for an account without the task permission, and is requested once the stored account is granted it, on the same user graph. */
    @Test
    fun entitySyncFollowsThePermissions() = runUnitTest {
        withApplication {
            ClientFlags.set { it.copy(tasks = true) }
            mockServer.logins = mockServer.logins.mapValues { [_, authentication] ->
                authentication.copy(account = authentication.account.copy(permissions = authentication.account.permissions - PermissionType.TASK))
            }
            login()
            val userGraph = Application.userDependency.filterNotNull().first()
            val jobs = dependency.get().scheduler.observeActiveJobs()
            withContext(context = Dispatchers.Default) {
                withTimeout(timeout = 10.seconds) {
                    val synced = jobs.first { jobs -> jobs.any { it.entityType == EntityType.REGISTRY } }
                    assertTrue(actual = synced.none { it.entityType == EntityType.TASK })

                    dependency.get().database.accountQueries.upsertAccount(Account = FakeData.adminAccount.toAccountSchema())
                    jobs.first { jobs -> jobs.any { it.entityType == EntityType.TASK } }
                }
            }
            assertSame(expected = userGraph, actual = Application.userDependency.value)
        }
    }

    /** Verifies that resetting clears the signed in user and starts the application again. */
    @Test
    fun resetRestartsSignedOut() = runUnitTest {
        withApplication {
            login()
            Application.userDependency.filterNotNull().first()

            Application.reset()

            assertSame(expected = dependency.get(), actual = Application.dependency.filterNotNull().first())
            assertNull(actual = Application.userDependency.value)
        }
    }

    /** Verifies that resetting with a server address signs the user out and changes the server, that another reset keeps it, and that the address built into the app can be set again. */
    @Test
    fun resetChangesTheServer() = runUnitTest {
        withApplication {
            login()
            Application.userDependency.filterNotNull().first()

            Application.reset(serverAddress = "https://other.example.com")
            Application.dependency.filterNotNull().first()
            assertEquals(expected = "https://other.example.com", actual = ServerAddress.value)
            assertNull(actual = Application.userDependency.value)

            Application.reset()
            Application.dependency.filterNotNull().first()
            assertEquals(expected = "https://other.example.com", actual = ServerAddress.value)

            Application.reset(serverAddress = ServerAddress.initialValue)
            Application.dependency.filterNotNull().first()
            assertEquals(expected = ServerAddress.initialValue, actual = ServerAddress.value)
        }
    }

    /** Verifies that a reset still completes when the coroutine that requested it is canceled, as the screen that requests it is once the application stops. */
    @Test
    fun resetCompletesWhenCallerIsCancelled() = runUnitTest {
        withApplication {
            login()
            Application.userDependency.filterNotNull().first()

            coroutineScope { launch(start = CoroutineStart.UNDISPATCHED) { Application.reset() }.cancel() }

            withContext(context = Dispatchers.Default) {
                withTimeout(timeout = 10.seconds) {
                    dependency.get().userGraph.useCases.authenticationUseCases.observeCurrentAccount().first { it == null }
                    Application.dependency.filterNotNull().first()
                }
            }
            assertSame(expected = dependency.get(), actual = Application.dependency.value)
            assertNull(actual = Application.userDependency.value)
        }
    }

    /** Verifies that releasing stops the application, closes its database, and leaves a new graph for the next start. */
    @Test
    fun releaseClosesTheDatabase() = runUnitTest {
        val sqlDriver = ClosingSqlDriver(driver = createMockSqlDriver())
        val graph = LazyData { createDependency(sqlDriverFactory = { sqlDriver }, httpEngineFactory = { httpClientEngine }) }
        Application.appGraph = graph
        try {
            Application.start()
            assertTrue(actual = Application.await(), message = "the application did not initialize")

            Application.release()

            assertNull(actual = Application.dependency.value)
            assertTrue(actual = sqlDriver.closed)
            assertNotSame(illegal = graph, actual = Application.appGraph)
            assertNull(actual = Application.appGraph.peek())
        } finally {
            Application.stop()
        }
    }

    /** Verifies that starting recreates a database not created from the current schema and resets the files that refer to its rows, and that the next start leaves the recreated database as it is. */
    @Test
    fun startRecreatesAnOutdatedDatabase() = runUnitTest {
        val sqlDriver = createMockSqlDriver()
        sqlDriver.execute(identifier = null, sql = "CREATE TABLE Stale (id TEXT)", parameters = 0).await()
        AppFile.currentUser.save { "stale-user" }
        Application.appGraph = LazyData { createDependency(sqlDriverFactory = { sqlDriver }, httpEngineFactory = { httpClientEngine }) }
        try {
            Application.start()
            assertTrue(actual = Application.await(), message = "the application did not initialize")
            assertFalse(actual = "Stale" in sqlDriver.getTableNames())
            assertTrue(actual = "Session" in sqlDriver.getTableNames())
            assertNull(actual = AppFile.currentUser.cache().value)

            Application.stop()
            sqlDriver.execute(identifier = null, sql = "CREATE TABLE Stale (id TEXT)", parameters = 0).await()
            Application.start()
            assertTrue(actual = Application.await(), message = "the application did not initialize")
            assertTrue(actual = "Stale" in sqlDriver.getTableNames())
        } finally {
            Application.stop()
        }
    }

    /**
     * A [SqlDriver] that records whether it was closed.
     *
     * @param driver The driver it delegates to.
     */
    private class ClosingSqlDriver(private val driver: SqlDriver): SqlDriver by driver {
        /** Whether [close] was called. */
        var closed: Boolean = false
            private set

        override fun close() {
            closed = true
            driver.close()
        }
    }
}
