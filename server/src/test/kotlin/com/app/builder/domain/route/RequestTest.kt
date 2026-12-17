package com.app.builder.domain.route

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.locale.toInstant
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.core.telemetry.TelemetryEngine
import com.app.builder.data.http.Header
import com.app.builder.data.http.Query
import com.app.builder.domain.task.Task
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped

class RequestTest: TestCase() {

    /** Verifies that receive() deserializes a valid body and rejects a malformed one with 400. */
    @Test
    fun receive() = runServerTest {
        installRouting()
        application {
            routing {
                post("/test/receive") {
                    val task = call.receive<Task>() ?: return@post
                    call.respondSafely(status = HttpStatusCode.OK, message = task)
                }
            }
        }

        val client = createClient(token = null)
        val invalidResponse = client.post(urlString = "/test/receive") {
            contentType(type = ContentType.Application.Json)
            setBody(body = "not a task")
        }
        assertEquals(expected = HttpStatusCode.BadRequest, actual = invalidResponse.status)

        val validResponse = client.post(urlString = "/test/receive") {
            contentType(type = ContentType.Application.Json)
            setBody(body = FakeData.task)
        }
        assertEquals(expected = HttpStatusCode.OK, actual = validResponse.status)
        assertEquals(expected = FakeData.task, actual = validResponse.body<Task>().unstamped())
    }

    /** Verifies that receive() rejects a malformed body with 400 without any part of the body reaching the telemetry. */
    @Test
    fun receiveDoesNotLogBody() = runServerTest {
        installRouting()
        application {
            routing {
                post("/test/receive") {
                    call.receive<Task>() ?: return@post
                    call.respondSafely(status = HttpStatusCode.OK, message = "ok")
                }
            }
        }
        val logged = mutableListOf<String>()
        Telemetry.engines += object: TelemetryEngine {
            override fun info(tag: String, message: String) {
                logged += message
            }

            override fun error(tag: String, message: String, throwable: Throwable?) {
                logged += message
                logged += generateSequence(seed = throwable) { it.cause }.map { it.message.orEmpty() }
            }

            override fun feedback(message: String) {
                logged += message
            }
        }
        val secret = "Sup3rSecretMarker"

        val response = createClient(token = null).post(urlString = "/test/receive") {
            contentType(type = ContentType.Application.Json)
            setBody(body = """{"name":"$secret",}""")
        }

        assertEquals(expected = HttpStatusCode.BadRequest, actual = response.status)
        assertFalse(actual = logged.any { it.contains(other = secret) }, message = logged.filter { it.contains(other = secret) }.joinToString(separator = "\n"))
    }

    /** Verifies that validateTime() rejects missing or future timestamps with 400, accepts current ones under any header casing, and is skipped in development mode. */
    @Test
    fun validateTime() = runServerTest {
        installRouting()
        application {
            routing {
                get("/test/time") {
                    if (!call.validateTime(skip = false)) return@get
                    call.respondSafely(status = HttpStatusCode.OK, message = "ok")
                }
                get("/test/time-development") {
                    if (!call.validateTime(skip = true)) return@get
                    call.respondSafely(status = HttpStatusCode.OK, message = "ok")
                }
            }
        }

        val client = createClient(token = null, registryHeaders = false)
        val current = now().toString()
        val future = (now() + 10.minutes).toString()

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.get(urlString = "/test/time").status)
        assertEquals(
            expected = HttpStatusCode.BadRequest,
            actual = client.get(urlString = "/test/time") { header(key = Header.RequestUtc.header, value = current) }.status
        )
        assertEquals(
            expected = HttpStatusCode.BadRequest,
            actual = client.get(urlString = "/test/time") {
                header(key = Header.RequestUtc.header, value = future)
                header(key = Header.RequestSentUtc.header, value = current)
            }.status
        )
        assertEquals(
            expected = HttpStatusCode.BadRequest,
            actual = client.get(urlString = "/test/time") {
                header(key = Header.RequestUtc.header, value = current)
                header(key = Header.RequestSentUtc.header, value = future)
            }.status
        )
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = client.get(urlString = "/test/time") {
                header(key = Header.RequestUtc.header, value = current)
                header(key = Header.RequestSentUtc.header, value = current)
            }.status
        )
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = client.get(urlString = "/test/time") {
                header(key = Header.RequestUtc.header.lowercase(), value = current)
                header(key = Header.RequestSentUtc.header.lowercase(), value = current)
            }.status
        )
        assertEquals(expected = HttpStatusCode.OK, actual = client.get(urlString = "/test/time-development").status)
    }

    /** Verifies that validateLastSync() lets a full sync and a watermark within the tombstone retention through, and rejects an older watermark with 410. */
    @Test
    fun validateLastSync() = runServerTest {
        installRouting()
        application {
            routing {
                get("/test/last-sync") {
                    val lastSyncUtc = call.request.queryParameters[Query.LastSyncUtc.parameter]?.toInstant() ?: Instant.UNIX_EPOCH
                    if (!call.validateLastSync(lastSyncUtc = lastSyncUtc)) return@get
                    call.respondSafely(status = HttpStatusCode.OK, message = "ok")
                }
            }
        }

        val client = createClient(token = null)
        val retention = ServerConfigs.value.tombstoneRetention.milliseconds

        assertEquals(expected = HttpStatusCode.OK, actual = client.get(urlString = "/test/last-sync").status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.get(urlString = "/test/last-sync?${Query.LastSyncUtc.parameter}=${Instant.UNIX_EPOCH}").status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.get(urlString = "/test/last-sync?${Query.LastSyncUtc.parameter}=${now() - retention + 1.minutes}").status)
        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(urlString = "/test/last-sync?${Query.LastSyncUtc.parameter}=${now() - retention - 1.minutes}").status)
    }
}
