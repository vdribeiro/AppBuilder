package com.app.builder.data.http.plugin

import kotlin.test.Test
import kotlin.test.assertContains
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.header
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.toInstant
import com.app.builder.core.platform.OS
import com.app.builder.core.platform.Property
import com.app.builder.data.http.Header
import com.app.builder.data.http.URL
import com.app.builder.test.TestCase

class InterceptorTest: TestCase() {

    /** Verifies that every response carries the server arrive and sent times, and the server name and version when they are configured. */
    @Test
    fun injectsServerHeaders() = runServerTest {
        application {
            installInterceptor()
            routing { get(path = "/test") { call.respondText(text = "ok") } }
        }
        val client = createClient(token = null)

        val response = client.get(urlString = "/test")
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertNotNull(actual = response.headers[Header.ServerArriveUtc.header]?.toInstant())
        assertNotNull(actual = response.headers[Header.ServerSentUtc.header]?.toInstant())
        assertEquals(expected = Property.serverName, actual = response.headers[Header.ServerName.header])
        assertEquals(expected = Property.serverVersion, actual = response.headers[Header.ServerVersion.header])
    }

    /** Verifies that a header already set by the route is kept rather than overwritten or duplicated. */
    @Test
    fun keepsHeadersSetByTheRoute() = runServerTest {
        application {
            installInterceptor()
            routing {
                get(path = "/test") {
                    call.response.header(name = Header.ServerSentUtc.header, value = "route")
                    call.respondText(text = "ok")
                }
            }
        }
        val client = createClient(token = null)

        val response = client.get(urlString = "/test")
        assertEquals(expected = listOf("route"), actual = response.headers.getAll(name = Header.ServerSentUtc.header))
    }

    /** Verifies that an older app version is refused with the update link of its operating system, on any kind of request. */
    @Test
    fun refusesOlderVersions() = runServerTest {
        ServerFlags.set { it.copy(probe = true) }
        ServerConfigs.set { it.copy(minClientVersion = "1.10.0", updateLinkAndroid = "https://example.com/android") }
        installRouting()
        val client = createClient(token = null)

        listOf(
            client.get(urlString = URL.ClientFlags.path) { header(key = Header.AppVersion.header, value = "1.9.0") },
            client.head(urlString = URL.Probe.path) { header(key = Header.AppVersion.header, value = "1.9.0") },
        ).forEach { response ->
            assertEquals(expected = HttpStatusCode.UpgradeRequired, actual = response.status)
            assertEquals(expected = "https://example.com/android", actual = response.headers[Header.UpdateLink.header])
        }
    }

    /** Verifies that each operating system gets its own update link, and none when its link is empty, it is the web or it is unknown. */
    @Test
    fun sendsTheUpdateLinkOfTheOperatingSystem() = runServerTest {
        ServerConfigs.set {
            it.copy(
                minClientVersion = "2.0.0",
                updateLinkAndroid = "https://example.com/android",
                updateLinkIos = "https://example.com/ios",
                updateLinkMac = "https://example.com/mac",
                updateLinkWindows = "https://example.com/windows",
                updateLinkLinux = "https://example.com/linux"
            )
        }
        installRouting()
        val client = createClient(token = null)
        suspend fun updateLink(os: OS): String? {
            val response = client.get(urlString = URL.ClientFlags.path) { header(key = Header.Os.header, value = os.toString()) }
            assertEquals(expected = HttpStatusCode.UpgradeRequired, actual = response.status)
            return response.headers[Header.UpdateLink.header]
        }

        assertEquals(expected = "https://example.com/android", actual = updateLink(os = OS.Android))
        assertEquals(expected = "https://example.com/ios", actual = updateLink(os = OS.Ios))
        assertEquals(expected = "https://example.com/mac", actual = updateLink(os = OS.Mac))
        assertEquals(expected = "https://example.com/windows", actual = updateLink(os = OS.Windows))
        assertEquals(expected = "https://example.com/linux", actual = updateLink(os = OS.Linux))
        assertNull(actual = updateLink(os = OS.Web))
        assertNull(actual = updateLink(os = OS.Unknown))

        ServerConfigs.set { it.copy(updateLinkLinux = "") }
        assertNull(actual = updateLink(os = OS.Linux))
    }

    /** Verifies that a request from a web page refused for its app version keeps its CORS headers and exposes the update link, so the browser lets the app read it. */
    @Test
    fun refusalKeepsCorsHeaders() = runServerTest {
        ServerConfigs.set { it.copy(minClientVersion = "2.0.0") }
        installRouting()
        val client = createClient(token = null)
        val origin = "http://localhost:8010"

        val response = client.get(urlString = URL.ClientFlags.path) { header(key = HttpHeaders.Origin, value = origin) }

        assertEquals(expected = HttpStatusCode.UpgradeRequired, actual = response.status)
        assertEquals(expected = origin, actual = response.headers[HttpHeaders.AccessControlAllowOrigin])
        assertContains(charSequence = response.headers[HttpHeaders.AccessControlExposeHeaders].orEmpty(), other = Header.UpdateLink.header, ignoreCase = true)
    }

    /** Verifies that a request from an origin CORS refuses is answered once, with its refusal, also from an older app version. */
    @Test
    fun corsRefusalComesFirst() = runServerTest {
        ServerConfigs.set { it.copy(minClientVersion = "2.0.0") }
        installRouting()
        val client = createClient(token = null)

        val response = client.get(urlString = URL.ClientFlags.path) { header(key = HttpHeaders.Origin, value = "https://evil.example") }

        assertEquals(expected = HttpStatusCode.Forbidden, actual = response.status)
    }

    /** Verifies that the minimum version, a newer one and a request without a version are answered. */
    @Test
    fun answersOtherVersions() = runServerTest {
        ServerConfigs.set { it.copy(minClientVersion = "1.0.0") }
        installRouting()
        val client = createClient(token = null, registryHeaders = false)

        listOf("1.0.0", "1.0.1", null).forEach { version ->
            val response = client.get(urlString = URL.ClientFlags.path) { version?.let { header(key = Header.AppVersion.header, value = it) } }
            assertEquals(expected = HttpStatusCode.OK, actual = response.status, message = version)
        }
    }
}
