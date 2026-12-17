package com.app.builder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.uuid.Uuid
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import io.ktor.http.HttpStatusCode
import com.app.builder.Dependency.getUserDependency
import com.app.builder.Dependency.getUserGraph
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.database.NoOpSqlDriver
import com.app.builder.data.database.SessionSchema
import com.app.builder.data.database.createMockSqlDriver
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.NoOpHttpClientEngine
import com.app.builder.data.http.TestEngine
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.plugin.UnauthorizedException
import com.app.builder.data.http.respondMock
import com.app.builder.domain.gateway.authentication.encrypt
import com.app.builder.domain.gateway.authentication.toAccountSchema
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class DependencyTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** Verifies that a user graph retains the original app graph and carries the given user UUID. */
    @Test
    fun noOpDependency() = runUnitTest {
        val dependency = Dependency.AppGraph(
            sqlDriver = NoOpSqlDriver,
            httpClientEngine = NoOpHttpClientEngine
        )
        val userGraph = dependency.getUserDependency(account = FakeData.adminAccount)

        assertEquals(expected = FakeData.adminUser.uuid, actual = userGraph.userUuid)
        assertEquals(expected = dependency, actual = userGraph.dependency)
    }

    /** Verifies that a null or guest UUID resolves to the guest graph, a user with a stored account to their own graph, and an unknown user to nothing. */
    @Test
    fun getUserGraph() = runUnitTest {
        val appGraph = dependency.get()
        appGraph.database.accountQueries.upsertAccount(Account = FakeData.account.toAccountSchema())

        assertSame(expected = appGraph.userGraph, actual = appGraph.getUserGraph(userUuid = null))
        assertSame(expected = appGraph.userGraph, actual = appGraph.getUserGraph(userUuid = Dependency.guestAccount.userUuid))
        assertEquals(expected = FakeData.user.uuid, actual = appGraph.getUserGraph(userUuid = FakeData.user.uuid)?.userUuid)
        assertNull(actual = appGraph.getUserGraph(userUuid = uuid()))
    }

    /** Verifies that a user graph is reused when the account's permissions or disabled state change, taking the given account as its current one. */
    @Test
    fun getUserDependencyKeepsTheGraphOnAccessChange() = runUnitTest {
        val appGraph = dependency.get()
        val userGraph = appGraph.getUserDependency(account = FakeData.account)

        val granted = FakeData.account.copy(permissions = FakeData.account.permissions + (PermissionType.TASK to Permission.WRITE))
        assertSame(expected = userGraph, actual = appGraph.getUserDependency(account = granted))
        assertEquals(expected = granted, actual = userGraph.account.value)

        val disabled = granted.copy(deletedAt = now())
        assertSame(expected = userGraph, actual = appGraph.getUserDependency(account = disabled))
        assertEquals(expected = disabled, actual = userGraph.account.value)
    }

    /** Verifies that the use cases of a user graph apply the account's latest permissions: an observed list fills once reading is granted and empties once it is revoked, and a write refused before is accepted once granted. */
    @Test
    fun useCasesApplyTheLatestPermissions() = runUnitTest {
        val appGraph = dependency.get()
        val denied = FakeData.account.copy(permissions = emptyMap())
        val taskUseCases = appGraph.getUserDependency(account = denied).useCases.taskUseCases
        val emissions = Channel<List<Uuid>>(capacity = Channel.UNLIMITED)
        backgroundScope.launch { taskUseCases.observeTasks().collect { tasks -> emissions.send(element = tasks.map { it.uuid }) } }
        assertEquals(expected = emptyList(), actual = emissions.receive())

        taskUseCases.upsertTask(task = FakeData.task)
        appGraph.getUserDependency(account = denied.copy(permissions = mapOf(PermissionType.TASK to Permission.WRITE)))
        assertEquals(expected = emptyList(), actual = emissions.receive())

        taskUseCases.upsertTask(task = FakeData.task)
        assertEquals(expected = listOf(element = FakeData.task.uuid), actual = emissions.receive())

        appGraph.getUserDependency(account = denied)
        assertEquals(expected = emptyList(), actual = emissions.receive())
    }

    /** Verifies that a request whose access and refresh tokens are both rejected fails with the unauthorized response instead of waiting on the refresh forever. */
    @Test
    fun rejectedRefreshFailsRequest() = runUnitTest {
        val appGraph = Dependency.AppGraph(
            sqlDriver = createMockSqlDriver(),
            httpClientEngine = TestEngine { respondMock(status = HttpStatusCode.Unauthorized) }
        )
        val userGraph = appGraph.getUserDependency(account = FakeData.adminAccount)
        val bearer = assertNotNull(actual = FakeData.expiredBearerToken.encrypt())
        appGraph.database.sessionQueries.upsertSession(
            SessionSchema(
                userUuid = FakeData.adminUser.uuid,
                username = FakeData.adminCredentials.username,
                salt = "salt",
                verifier = "verifier",
                accessToken = bearer.accessToken,
                refreshToken = bearer.refreshToken,
                expiredAt = null,
                tagVerifier = null,
                tagPinVerifier = null,
                tagAttempts = 0
            )
        )

        val result = userGraph.httpClient.get<ClientFlags>(request = HttpRequest(url = URL.ClientFlags))

        assertIs<UnauthorizedException>(value = assertIs<HttpResult.Error<ClientFlags>>(value = result).error)
    }
}
