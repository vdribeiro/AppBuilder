package com.app.builder.data.http.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.cancel
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.launch
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.api.Send
import io.ktor.client.plugins.api.createClientPlugin
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.ContentType
import io.ktor.http.Headers
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import com.app.builder.App
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.core.telemetry.TelemetryEngine
import com.app.builder.data.http.Header
import com.app.builder.data.http.RequiredUpdate
import com.app.builder.data.http.TestEngine
import com.app.builder.data.http.baseUrl
import com.app.builder.data.http.respondMock
import com.app.builder.data.storage.CoreFile
import com.app.builder.data.storage.file.DeviceInfoFile
import com.app.builder.test.TestCase

class InterceptorTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ClientFlags.set { it.copy(http = true) }
    }

    /** Verifies requests throw when the network flag is disabled. */
    @Test
    fun throwsWhenNetworkDisabled() = runUnitTest {
        ClientFlags.set { it.copy(http = false) }

        val client = HttpClient(engine = TestEngine { respondMock() }) {
            installInterceptor()
        }

        assertFailsWith<NetworkDisabledException> {
            client.get(urlString = baseUrl)
        }
    }

    /** Verifies requests throw when the internet is unavailable. */
    @Test
    fun throwsWhenInternetUnavailable() = runUnitTest {
        val client = HttpClient(engine = TestEngine { respondMock() }) {
            installInterceptor(isInternetAvailable = { false })
        }

        assertFailsWith<InternetDisabledException> {
            client.get(urlString = baseUrl)
        }
    }

    /** Verifies default headers are injected while existing headers set by the caller are respected. */
    @Test
    fun injectsDefaultHeadersAndRespectsExisting() = runUnitTest {
        var headers: Headers? = null
        val client = HttpClient(engine = TestEngine { request ->
            headers = request.headers
            respondMock()
        }) {
            installInterceptor()
        }

        client.get(urlString = baseUrl) {
            header(key = Header.AppName.header, value = "custom-app-name")
        }

        val sentHeaders = assertNotNull(actual = headers)
        assertEquals(expected = "application/json", actual = sentHeaders[HttpHeaders.Accept])
        assertTrue(actual = sentHeaders[Header.RequestUuid.header]!!.isNotBlank())
        assertTrue(actual = sentHeaders[Header.RequestUtc.header]!!.isNotBlank())
        assertTrue(actual = sentHeaders[Header.RequestSentUtc.header]!!.isNotBlank())
        assertTrue(actual = sentHeaders[Header.DeviceUuid.header]!!.isNotBlank())
        assertEquals(expected = "custom-app-name", actual = sentHeaders[Header.AppName.header])
    }

    /** Verifies an unauthorized response causes an unauthorized exception to be thrown. */
    @Test
    fun throwsUnauthorizedOnUnauthorizedResponse() = runUnitTest {
        val client = HttpClient(engine = TestEngine { respondMock(status = HttpStatusCode.Unauthorized) }) {
            installInterceptor()
        }

        assertFailsWith<UnauthorizedException> {
            client.get(urlString = baseUrl)
        }
    }

    /** Verifies a gone response causes a gone exception to be thrown. */
    @Test
    fun throwsGoneOnGoneResponse() = runUnitTest {
        val client = HttpClient(engine = TestEngine { respondMock(status = HttpStatusCode.Gone) }) {
            installInterceptor()
        }

        assertFailsWith<GoneException> {
            client.get(urlString = baseUrl)
        }
    }

    /** Verifies that every request carries the app version and its number. */
    @Test
    fun sendsTheAppVersion() = runUnitTest {
        var headers = headersOf()
        val client = HttpClient(engine = TestEngine { request ->
            headers = request.headers
            respondMock(status = HttpStatusCode.OK)
        }) {
            installInterceptor()
        }

        client.get(urlString = baseUrl)

        assertEquals(expected = App.version, actual = headers[Header.AppVersion.header])
        assertEquals(expected = App.versionNumber.toString(), actual = headers[Header.AppVersionNumber.header])
    }

    /** Verifies that a response refusing the app version sets the required update with its link, and that no request is sent after it. */
    @Test
    fun refusedAppVersionRequiresAnUpdate() = runUnitTest {
        var requests = 0
        val client = HttpClient(engine = TestEngine {
            requests++
            respond(
                content = "",
                status = HttpStatusCode.UpgradeRequired,
                headers = headersOf(name = Header.UpdateLink.header, value = "https://example.com")
            )
        }) {
            installInterceptor()
        }

        repeat(times = 2) {
            assertFailsWith<UpdateRequiredException> { client.get(urlString = baseUrl) }
        }

        assertEquals(expected = RequiredUpdate(link = "https://example.com"), actual = RequiredUpdate.value)
        assertEquals(expected = 1, actual = requests)
    }

    /** Verifies that a response refusing the app version without an update link still requires an update. */
    @Test
    fun refusedAppVersionWithoutALinkRequiresAnUpdate() = runUnitTest {
        val client = HttpClient(engine = TestEngine { respondMock(status = HttpStatusCode.UpgradeRequired) }) {
            installInterceptor()
        }

        assertFailsWith<UpdateRequiredException> { client.get(urlString = baseUrl) }

        assertEquals(expected = RequiredUpdate(link = null), actual = RequiredUpdate.value)
    }

    /** Verifies an error response status causes an unsuccessful status exception to be thrown. */
    @Test
    fun throwsUnsuccessfulStatusOnErrorResponse() = runUnitTest {
        val client = HttpClient(engine = TestEngine { respondMock(status = HttpStatusCode.InternalServerError) }) {
            installInterceptor()
        }

        assertFailsWith<UnsuccessfulStatusException> {
            client.get(urlString = baseUrl)
        }
    }

    /** Verifies a not-modified response does not throw. */
    @Test
    fun doesNotThrowOnNotModifiedResponse() = runUnitTest {
        val client = HttpClient(engine = TestEngine { respondMock(status = HttpStatusCode.NotModified) }) {
            installInterceptor()
        }

        val response = client.get(urlString = baseUrl)

        assertEquals(expected = HttpStatusCode.NotModified, actual = response.status)
    }

    /** Verifies a switching-protocols response does not throw. */
    @Test
    fun doesNotThrowOnSwitchingProtocolsResponse() = runUnitTest {
        val client = HttpClient(engine = TestEngine { respondMock(status = HttpStatusCode.SwitchingProtocols) }) {
            installInterceptor()
        }

        val response = client.get(urlString = baseUrl)

        assertEquals(expected = HttpStatusCode.SwitchingProtocols, actual = response.status)
    }

    /** Verifies the clock offset is synchronized from server response headers. */
    @Test
    fun synchronizesClockFromServerHeaders() = runUnitTest {
        assertNull(actual = CoreFile.deviceInfo.cache().value.orEmpty()[DeviceInfoFile.Key.CLOCK_OFFSET])

        val client = HttpClient(engine = TestEngine { request ->
            val sentUtc = request.headers[Header.RequestSentUtc.header].orEmpty()
            respond(
                content = "",
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                    Header.ServerArriveUtc.header to listOf(sentUtc),
                    Header.ServerSentUtc.header to listOf(sentUtc),
                )
            )
        }) {
            installInterceptor()
        }

        client.get(urlString = baseUrl)

        assertNotNull(actual = CoreFile.deviceInfo.cache().value.orEmpty()[DeviceInfoFile.Key.CLOCK_OFFSET])
    }

    /** Verifies a failure is reported through telemetry when clock headers are missing from the response. */
    @Test
    fun reportsFailureWhenClockHeadersAreMissing() = runUnitTest {
        val messages = mutableListOf<String>()
        Telemetry.engines += object: TelemetryEngine {
            override fun info(tag: String, message: String) {}
            override fun error(tag: String, message: String, throwable: Throwable?) {
                if (tag == "Interceptor") messages.add(message)
            }

            override fun feedback(message: String) {}
        }

        val client = HttpClient(engine = TestEngine { respondMock() }) {
            installInterceptor()
        }

        client.get(urlString = baseUrl)

        assertTrue(actual = messages.isNotEmpty())
    }

    /** Verifies a cancellation during clock synchronization cancels the request without reporting a failure through telemetry. */
    @Test
    fun propagatesCancellationDuringClockSynchronization() = runUnitTest {
        val messages = mutableListOf<String>()
        Telemetry.engines += object: TelemetryEngine {
            override fun info(tag: String, message: String) {}
            override fun error(tag: String, message: String, throwable: Throwable?) {
                if (tag == "Interceptor") messages.add(message)
            }

            override fun feedback(message: String) {}
        }

        val client = HttpClient(engine = TestEngine { request ->
            val sentUtc = request.headers[Header.RequestSentUtc.header].orEmpty()
            respond(
                content = "",
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                    Header.ServerArriveUtc.header to listOf(sentUtc),
                    Header.ServerSentUtc.header to listOf(sentUtc),
                )
            )
        }) {
            installInterceptor()
            install(plugin = createClientPlugin(name = "Cancel") {
                on(hook = Send) { request ->
                    proceed(requestBuilder = request).also { currentCoroutineContext().cancel() }
                }
            })
        }

        val job = launch { client.get(urlString = baseUrl) }
        job.join()

        assertTrue(actual = job.isCancelled)
        assertTrue(actual = messages.isEmpty())
        assertNull(actual = CoreFile.deviceInfo.cache().value.orEmpty()[DeviceInfoFile.Key.CLOCK_OFFSET])
    }

    /** Verifies a failure is reported through telemetry when the clock offset cannot be computed from the server headers. */
    @Test
    fun reportsFailureWhenClockOffsetCannotBeComputed() = runUnitTest {
        val messages = mutableListOf<String>()
        Telemetry.engines += object: TelemetryEngine {
            override fun info(tag: String, message: String) {}
            override fun error(tag: String, message: String, throwable: Throwable?) {
                if (tag == "Interceptor") messages.add(message)
            }

            override fun feedback(message: String) {}
        }

        val client = HttpClient(engine = TestEngine {
            respond(
                content = "",
                status = HttpStatusCode.OK,
                headers = headersOf(
                    HttpHeaders.ContentType to listOf(ContentType.Application.Json.toString()),
                    Header.ServerArriveUtc.header to listOf("+1000000000-01-01T00:00:00Z"),
                    Header.ServerSentUtc.header to listOf("-1000000000-01-01T00:00:00Z"),
                )
            )
        }) {
            installInterceptor()
        }

        client.get(urlString = baseUrl)

        assertTrue(actual = "Failed to synchronize clock" in messages)
        assertNull(actual = CoreFile.deviceInfo.cache().value.orEmpty()[DeviceInfoFile.Key.CLOCK_OFFSET])
    }
}
