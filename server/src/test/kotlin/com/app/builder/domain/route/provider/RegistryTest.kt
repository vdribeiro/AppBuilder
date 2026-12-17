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
import com.app.builder.domain.registry.Registry
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase

class RegistryTest: TestCase() {

    /** Verifies that fetching registries requires authentication, returns every registry to a user with read permission and only its own to any other user. */
    @Test
    fun getRegistries() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.Registries, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

        val client = createClient(token = null)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.Registries)).status)

        val userClient = createClient(token = bearerToken.accessToken)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        val emptyResponse = adminClient.get(request = request)
        assertEquals(expected = HttpStatusCode.OK, actual = emptyResponse.status)
        assertTrue(actual = emptyResponse.body<List<Registry>>().isEmpty())

        val userRegistry = FakeData.registry.copy(requestUuid = uuid(), userUuid = FakeData.user.uuid)
        dependency.get().useCases.registryUseCases.upsertRegistry(registry = FakeData.registry)
        dependency.get().useCases.registryUseCases.upsertRegistry(registry = userRegistry)

        val listResponse = adminClient.get(request = request)
        assertEquals(expected = HttpStatusCode.OK, actual = listResponse.status)
        assertEquals(expected = 2, actual = listResponse.body<List<Registry>>().size)

        val ownResponse = userClient.get(request = request)
        assertEquals(expected = HttpStatusCode.OK, actual = ownResponse.status)
        assertEquals(expected = listOf(element = userRegistry.requestUuid), actual = ownResponse.body<List<Registry>>().map { it.requestUuid })
    }
}
