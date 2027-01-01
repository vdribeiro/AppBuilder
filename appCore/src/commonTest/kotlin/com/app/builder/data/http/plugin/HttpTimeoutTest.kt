package com.app.builder.data.http.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.delay
import io.ktor.client.HttpClient
import io.ktor.client.plugins.HttpRequestTimeoutException
import io.ktor.client.plugins.HttpTimeoutCapability
import io.ktor.client.plugins.HttpTimeoutConfig
import io.ktor.client.plugins.timeout
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import com.app.builder.core.config.ClientConfigs
import com.app.builder.data.http.TestEngine
import com.app.builder.data.http.baseUrl
import com.app.builder.data.http.respondMock
import com.app.builder.test.TestCase

class HttpTimeoutTest: TestCase() {

    /** Verifies a timeout exception is thrown when the response is slower than the configured timeout. */
    @Test
    fun throwsOnSlowResponse() = runUnitTest {
        ClientConfigs.set { it.copy(httpRequestTimeoutMillis = 50L) }
        try {
            val client = HttpClient(engine = TestEngine {
                delay(timeMillis = 200L)
                respondMock()
            }) {
                installHttpTimeout()
            }

            assertFailsWith<HttpRequestTimeoutException> {
                client.get(urlString = "$baseUrl/slow")
            }
        } finally {
            ClientConfigs.reset()
        }
    }

    /** Verifies a timeout changed after the client was built applies to the next request. */
    @Test
    fun followsTheConfiguredTimeout() = runUnitTest {
        try {
            val client = HttpClient(engine = TestEngine {
                delay(timeMillis = 200L)
                respondMock()
            }) {
                installHttpTimeout()
            }
            assertEquals(expected = HttpStatusCode.OK, actual = client.get(urlString = "$baseUrl/slow").status)

            ClientConfigs.set { it.copy(httpRequestTimeoutMillis = 50L) }

            assertFailsWith<HttpRequestTimeoutException> {
                client.get(urlString = "$baseUrl/slow")
            }
        } finally {
            ClientConfigs.reset()
        }
    }

    /** Verifies that a request keeps the limits it sets, so a configured one does not cut it off, and takes the others from the configs. */
    @Test
    fun keepsTheTimeoutsOfTheRequest() = runUnitTest {
        ClientConfigs.set { it.copy(httpRequestTimeoutMillis = 50L) }
        try {
            var sent: HttpTimeoutConfig? = null
            val client = HttpClient(engine = TestEngine { request ->
                sent = request.getCapabilityOrNull(key = HttpTimeoutCapability)
                delay(timeMillis = 200L)
                respondMock()
            }) {
                installHttpTimeout()
            }

            val response = client.get(urlString = "$baseUrl/slow") {
                timeout {
                    socketTimeoutMillis = 10L
                    requestTimeoutMillis = HttpTimeoutConfig.INFINITE_TIMEOUT_MS
                }
            }

            assertEquals(expected = HttpStatusCode.OK, actual = response.status)
            assertEquals(expected = 10L, actual = sent?.socketTimeoutMillis)
            assertEquals(expected = HttpTimeoutConfig.INFINITE_TIMEOUT_MS, actual = sent?.requestTimeoutMillis)
            assertEquals(expected = ClientConfigs.value.httpConnectTimeoutMillis, actual = sent?.connectTimeoutMillis)
        } finally {
            ClientConfigs.reset()
        }
    }
}
