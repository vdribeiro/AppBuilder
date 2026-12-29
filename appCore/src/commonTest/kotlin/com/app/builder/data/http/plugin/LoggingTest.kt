package com.app.builder.data.http.plugin

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import io.ktor.client.HttpClient
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.core.telemetry.TelemetryEngine
import com.app.builder.data.http.TestEngine
import com.app.builder.data.http.baseUrl
import com.app.builder.data.http.respondMock
import com.app.builder.test.TestCase

class LoggingTest: TestCase() {

    /** Verifies request headers are logged through telemetry. */
    @Test
    fun logsRequestHeadersThroughTelemetry() = runUnitTest {
        val messages = mutableListOf<String>()
        Telemetry.engines += object: TelemetryEngine {
            override fun info(tag: String, message: String) {
                if (tag == "HttpLogging") messages.add(message)
            }

            override fun error(tag: String, message: String, throwable: Throwable?) {}
            override fun feedback(message: String) {}
        }

        val client = HttpClient(engine = TestEngine { respondMock() }) {
            installLogging()
        }

        client.get(urlString = baseUrl)

        assertTrue(actual = messages.isNotEmpty())
    }

    /** Verifies the value of the Authorization header is left out of the logs. */
    @Test
    fun hidesTheAuthorizationHeader() = runUnitTest {
        val messages = mutableListOf<String>()
        Telemetry.engines += object: TelemetryEngine {
            override fun info(tag: String, message: String) {
                if (tag == "HttpLogging") messages.add(message)
            }

            override fun error(tag: String, message: String, throwable: Throwable?) {}
            override fun feedback(message: String) {}
        }

        val client = HttpClient(engine = TestEngine { respondMock() }) {
            installLogging()
        }

        client.get(urlString = baseUrl) { header(key = HttpHeaders.Authorization, value = "Bearer secret-token") }

        assertTrue(actual = messages.any { it.contains(other = HttpHeaders.Authorization) })
        assertFalse(actual = messages.any { it.contains(other = "secret-token") })
    }
}
