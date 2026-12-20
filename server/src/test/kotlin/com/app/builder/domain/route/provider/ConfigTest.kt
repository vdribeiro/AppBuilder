package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import io.ktor.client.call.body
import io.ktor.http.HttpStatusCode
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.post
import com.app.builder.data.http.sse
import com.app.builder.data.serializer.decode
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.push.PushPayload
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped

class ConfigTest: TestCase() {

    /** Verifies that client flags and configs can be fetched without authentication. */
    @Test
    fun getClientConfigs() = runServerTest {
        installRouting()
        val client = createClient(token = null)

        assertEquals(expected = ClientFlags.value, actual = client.get(request = HttpRequest(url = URL.ClientFlags)).body<ClientFlags>().unstamped())
        assertEquals(expected = ClientConfigs.value, actual = client.get(request = HttpRequest(url = URL.ClientConfigs)).body<ClientConfigs>().unstamped())
    }

    /** Verifies that updating client flags and configs requires admin permission and persists valid values. */
    @Test
    fun updateClientConfigs() = runServerTest {
        installRouting()
        val client = createClient(token = bearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = HttpRequest(url = URL.ClientFlags), body = ClientFlags.value).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = HttpRequest(url = URL.ClientConfigs), body = ClientConfigs.value).status)

        val adminClient = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = adminClient.post(request = HttpRequest(url = URL.ClientFlags), body = "not a flag").status)

        val flags = ClientFlags.value.copy(http = !ClientFlags.value.scheduler)
        val flagsResponse = adminClient.post(request = HttpRequest(url = URL.ClientFlags), body = flags)
        assertEquals(expected = HttpStatusCode.OK, actual = flagsResponse.status)
        assertEquals(expected = flags, actual = flagsResponse.body<ClientFlags>().unstamped())
        assertEquals(expected = flags, actual = ClientFlags.value)

        val configs = ClientConfigs.value.copy(httpConnectTimeoutMillis = 1234L)
        val configsResponse = adminClient.post(request = HttpRequest(url = URL.ClientConfigs), body = configs)
        assertEquals(expected = HttpStatusCode.OK, actual = configsResponse.status)
        assertEquals(expected = configs, actual = configsResponse.body<ClientConfigs>().unstamped())
        assertEquals(expected = configs, actual = ClientConfigs.value)
    }

    /** Verifies that reading server flags and configs requires admin permission. */
    @Test
    fun getServerConfigs() = runServerTest {
        installRouting()
        val noConfigAuth = seedUser(registrationForm = FakeData.registrationForm(username = "no_config_user", permissions = mapOf(PermissionType.USER to PermissionType.USER.readOnly)))
        val noConfigClient = createClient(token = noConfigAuth.bearer.accessToken)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = noConfigClient.get(request = HttpRequest(url = URL.ServerFlags)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = noConfigClient.get(request = HttpRequest(url = URL.ServerConfigs)).status)

        val client = createClient(token = bearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.OK, actual = client.get(request = HttpRequest(url = URL.ServerFlags)).status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.get(request = HttpRequest(url = URL.ServerConfigs)).status)

        val adminClient = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = ServerFlags.value, actual = adminClient.get(request = HttpRequest(url = URL.ServerFlags)).body<ServerFlags>().unstamped())
        assertEquals(expected = ServerConfigs.value, actual = adminClient.get(request = HttpRequest(url = URL.ServerConfigs)).body<ServerConfigs>().unstamped())
    }

    /** Verifies that updating server flags and configs requires admin permission and persists valid values. */
    @Test
    fun updateServerConfigs() = runServerTest {
        installRouting()
        val client = createClient(token = bearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = HttpRequest(url = URL.ServerFlags), body = ServerFlags.value).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = HttpRequest(url = URL.ServerConfigs), body = ServerConfigs.value).status)

        val adminClient = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.BadRequest, actual = adminClient.post(request = HttpRequest(url = URL.ServerConfigs), body = "not a config").status)

        val flags = ServerFlags.value.copy(pushFirebase = !ServerFlags.value.pushFirebase)
        val flagsResponse = adminClient.post(request = HttpRequest(url = URL.ServerFlags), body = flags)
        assertEquals(expected = HttpStatusCode.OK, actual = flagsResponse.status)
        assertEquals(expected = flags, actual = flagsResponse.body<ServerFlags>().unstamped())
        assertEquals(expected = flags, actual = ServerFlags.value)

        val configs = ServerConfigs.value.copy(accessTokenValidity = 4321L)
        val configsResponse = adminClient.post(request = HttpRequest(url = URL.ServerConfigs), body = configs)
        assertEquals(expected = HttpStatusCode.OK, actual = configsResponse.status)
        assertEquals(expected = configs, actual = configsResponse.body<ServerConfigs>().unstamped())
        assertEquals(expected = configs, actual = ServerConfigs.value)
    }

    /** Verifies that unauthenticated requests to the protected server flags and configs endpoints are rejected. */
    @Test
    fun unauthenticatedServerConfigsAreRejected() = runServerTest {
        installRouting()
        val client = createClient(token = null)

        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.ServerFlags)).status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.get(request = HttpRequest(url = URL.ServerConfigs)).status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.ServerFlags), body = ServerFlags.value).status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.ServerConfigs), body = ServerConfigs.value).status)
    }

    /** Verifies that unauthenticated requests to update client flags and configs are rejected. */
    @Test
    fun unauthenticatedClientConfigUpdatesAreRejected() = runServerTest {
        installRouting()
        val client = createClient(token = null)

        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.ClientFlags), body = ClientFlags.value).status)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = client.post(request = HttpRequest(url = URL.ClientConfigs), body = ClientConfigs.value).status)
    }

    /** Verifies that updating client flags broadcasts a configs payload to the connected SSE clients. */
    @Test
    fun updateClientFlagsBroadcasts() = runServerTest {
        ServerFlags.set { it.copy(broadcastStream = true) }
        installRouting()
        val client = createClient(token = null)
        val adminClient = createClient(token = adminBearerToken.accessToken)

        var received: PushPayload? = null
        client.sse(
            request = HttpRequest(url = URL.Broadcast),
            onConnected = { launch { adminClient.post(request = HttpRequest(url = URL.ClientFlags), body = ClientFlags.value) } }
        ) { event ->
            received = event.data?.let { decode<PushPayload>(value = it) } ?: return@sse
            cancel()
        }

        assertIs<PushPayload.Configs>(value = received)
    }
}
