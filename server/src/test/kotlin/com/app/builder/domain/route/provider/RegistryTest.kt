package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import io.ktor.client.call.body
import io.ktor.http.HttpStatusCode
import com.app.builder.core.security.uuid
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.registry.Registry
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class RegistryTest: TestCase() {

    /** Verifies that fetching registries requires authentication, returns every registry to a user reading all of them and only its own to a user reading its own, and is forbidden for a user without the registry read permission. */
    @Test
    fun getRegistries() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.Registries, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.Registries)).status)

        val ownAuth = seedUser(registrationForm = FakeData.registrationForm(username = "own_registry_reader", permissions = mapOf(PermissionType.REGISTRY to mapOf(PermissionAction.READ to PermissionScope.MINE))))
        val ownClient = createClient(token = ownAuth.bearer.accessToken)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        val emptyResponse = adminClient.get(request = request)
        assertEquals(expected = HttpStatusCode.OK, actual = emptyResponse.status)
        assertTrue(actual = emptyResponse.body<List<Registry>>().isEmpty())

        val userRegistry = FakeData.registry.copy(requestUuid = uuid(), userUuid = ownAuth.user.uuid)
        dependency.get().useCases.registryUseCases.upsertRegistry(registry = FakeData.registry)
        dependency.get().useCases.registryUseCases.upsertRegistry(registry = userRegistry)

        val listResponse = adminClient.get(request = request)
        assertEquals(expected = HttpStatusCode.OK, actual = listResponse.status)
        assertEquals(expected = 2, actual = listResponse.body<List<Registry>>().size)

        val ownResponse = ownClient.get(request = request)
        assertEquals(expected = HttpStatusCode.OK, actual = ownResponse.status)
        assertEquals(expected = listOf(element = userRegistry.requestUuid), actual = ownResponse.body<List<Registry>>().map { it.requestUuid })

        // FakeData.account has no registry permission.
        assertEquals(expected = HttpStatusCode.Forbidden, actual = createClient(token = bearerToken.accessToken).get(request = request).status)
    }
}
