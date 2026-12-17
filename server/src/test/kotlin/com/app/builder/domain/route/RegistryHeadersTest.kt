package com.app.builder.domain.route

import kotlin.test.Test
import kotlin.test.assertEquals
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid
import com.app.builder.data.http.Header
import com.app.builder.domain.EntityType
import com.app.builder.domain.registry.Registry
import com.app.builder.test.TestCase

class RegistryHeadersTest: TestCase() {

    /** Verifies that validateRegistryHeaders() refuses a request missing a registry header with 400, and lets a request carrying all of them through. */
    @Test
    fun validateRegistryHeaders() = runServerTest {
        installRouting()
        application {
            routing {
                get("/test/registry-headers") {
                    if (!call.validateRegistryHeaders()) return@get
                    call.respondSafely(status = HttpStatusCode.OK, message = "valid")
                }
            }
        }

        assertEquals(expected = HttpStatusCode.BadRequest, actual = createClient(token = null, registryHeaders = false).get(urlString = "/test/registry-headers").status)
        assertEquals(expected = HttpStatusCode.OK, actual = createClient(token = null).get(urlString = "/test/registry-headers").status)
    }

    /** Verifies that toRegistry() returns null when the registry headers are missing, and correctly assembles a [Registry] when they are present. */
    @Test
    fun toRegistry() = runServerTest {
        installRouting()
        val entityUuid = uuid()
        val userUuid = uuid()
        application {
            routing {
                get("/test/registry") {
                    val registry = call.toRegistry(entityType = EntityType.TASK, entityUuid = entityUuid, userUuid = userUuid, payload = "payload")
                        ?: run {
                            call.respondSafely(status = HttpStatusCode.NotFound, message = "no registry")
                            return@get
                        }
                    call.respondSafely(status = HttpStatusCode.OK, message = registry)
                }
            }
        }

        val client = createClient(token = null, registryHeaders = false)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.get(urlString = "/test/registry").status)

        val requestUuid = uuid()
        val deviceUuid = uuid()
        val requestUtc = now()
        val response = client.get(urlString = "/test/registry") {
            header(key = Header.RequestUuid.header, value = requestUuid.toString())
            header(key = Header.RequestUtc.header, value = requestUtc.toString())
            header(key = Header.RequestSentUtc.header, value = requestUtc.toString())
            header(key = Header.AppVersion.header, value = "1.0.0")
            header(key = Header.Os.header, value = "android")
            header(key = Header.OsVersion.header, value = "14")
            header(key = Header.Brand.header, value = "Google")
            header(key = Header.Model.header, value = "Pixel 8")
            header(key = Header.DeviceUuid.header, value = deviceUuid.toString())
        }
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)

        val registry = response.body<Registry>()
        assertEquals(expected = requestUuid, actual = registry.requestUuid)
        assertEquals(expected = "GET", actual = registry.requestType)
        assertEquals(expected = userUuid, actual = registry.userUuid)
        assertEquals(expected = "1.0.0", actual = registry.appVersion)
        assertEquals(expected = deviceUuid, actual = registry.deviceUuid)
        assertEquals(expected = entityUuid, actual = registry.entityUuid)
        assertEquals(expected = EntityType.TASK, actual = registry.entityType)
        assertEquals(expected = "payload", actual = registry.payload)
    }
}
