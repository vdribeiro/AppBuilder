package com.app.builder

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNotSame
import kotlin.test.assertNull
import kotlin.test.assertSame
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
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.gateway.authentication.encrypt
import com.app.builder.domain.gateway.authentication.toAccountSchema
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

        assertEquals(expected = FakeData.adminUser.uuid, actual = userGraph.account.userUuid)
        assertEquals(expected = dependency, actual = userGraph.dependency)
    }

    /** Verifies that a null or guest UUID resolves to the guest graph, a user with a stored account to their own graph, and an unknown user to nothing. */
    @Test
    fun getUserGraph() = runUnitTest {
        val appGraph = dependency.get()
        appGraph.database.accountQueries.upsertAccount(Account = FakeData.account.toAccountSchema())

        assertSame(expected = appGraph.userGraph, actual = appGraph.getUserGraph(userUuid = null))
        assertSame(expected = appGraph.userGraph, actual = appGraph.getUserGraph(userUuid = Dependency.guestAccount.userUuid))
        assertEquals(expected = FakeData.user.uuid, actual = appGraph.getUserGraph(userUuid = FakeData.user.uuid)?.account?.userUuid)
        assertNull(actual = appGraph.getUserGraph(userUuid = uuid()))
    }

    /** Verifies that a user graph is reused while the account's permissions and disabled state are unchanged, and rebuilt with the new account when either changes. */
    @Test
    fun getUserDependencyRebuildsOnAccessChange() = runUnitTest {
        val appGraph = dependency.get()
        val userGraph = appGraph.getUserDependency(account = FakeData.account)

        assertSame(expected = userGraph, actual = appGraph.getUserDependency(account = FakeData.account.copy(username = "renamed", modifiedAt = now())))

        val granted = FakeData.account.copy(permissions = FakeData.account.permissions + (PermissionType.TASK to Permission.WRITE))
        val grantedGraph = appGraph.getUserDependency(account = granted)
        assertNotSame(illegal = userGraph, actual = grantedGraph)
        assertEquals(expected = granted, actual = grantedGraph.account)

        val disabled = granted.copy(deletedAt = now())
        assertNotSame(illegal = grantedGraph, actual = appGraph.getUserDependency(account = disabled))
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
                expiredAt = null
            )
        )

        val result = userGraph.httpClient.get<ClientFlags>(request = HttpRequest(url = URL.ClientFlags))

        assertIs<UnauthorizedException>(value = assertIs<HttpResult.Error<ClientFlags>>(value = result).error)
    }
}
