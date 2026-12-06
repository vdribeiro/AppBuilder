package com.app.builder.domain.route

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import kotlin.time.toJavaInstant
import kotlin.uuid.Uuid
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.http.ContentType
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.get
import io.ktor.server.routing.post
import io.ktor.server.routing.routing
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.UNIX_EPOCH
import com.app.builder.core.locale.now
import com.app.builder.core.locale.toInstant
import com.app.builder.core.platform.Env
import com.app.builder.core.security.uuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.core.telemetry.TelemetryEngine
import com.app.builder.data.http.Header
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.domain.EntityType
import com.app.builder.domain.Permission
import com.app.builder.domain.Registry
import com.app.builder.domain.Task
import com.app.builder.domain.permission.UserAccess
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm

class ExtensionsTest: TestCase() {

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

    /** Verifies that dataOrRespond() passes the data of a success through and answers each failure with its status code and message. */
    @Test
    fun dataOrRespond() = runServerTest {
        val outcomes = mapOf(
            "success" to Outcome.Success(data = "data"),
            "invalid" to Outcome.Invalid,
            "rejected" to Outcome.Rejected,
            "not-found" to Outcome.NotFound,
            "conflict" to Outcome.Conflict,
            "error" to Outcome.Error,
        )
        installRouting()
        application {
            routing {
                get("/test/outcome/{name}") {
                    val outcome = outcomes.getValue(key = call.parameters["name"].orEmpty())
                    val data = call.getOrRespond(outcome = outcome, conflict = "Custom conflict") ?: return@get
                    call.respondSafely(status = HttpStatusCode.OK, message = data)
                }
            }
        }

        val client = createClient(token = null)
        val expected = mapOf(
            "success" to (HttpStatusCode.OK to "data"),
            "invalid" to (HttpStatusCode.BadRequest to "Invalid request"),
            "rejected" to (HttpStatusCode.Unauthorized to "Unauthorized"),
            "not-found" to (HttpStatusCode.NotFound to "Not found"),
            "conflict" to (HttpStatusCode.Conflict to "Custom conflict"),
            "error" to (HttpStatusCode.InternalServerError to "Internal server error"),
        )
        expected.forEach { (name, response) ->
            val actual = client.get(urlString = "/test/outcome/$name")
            assertEquals(expected = response.first, actual = actual.status, message = name)
            assertEquals(expected = response.second, actual = actual.body<String>().unstamped(), message = name)
        }
    }

    /** Verifies that getUserUuid() extracts the subject from a valid token and rejects a token whose subject is not a UUID. */
    @Test
    fun getUserUuid() = runServerTest {
        installRouting()
        application {
            routing {
                authenticate {
                    get("/test/user-uuid") {
                        val userUuid = call.getUserUuid() ?: return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = userUuid)
                    }
                }
            }
        }

        val client = createClient(token = adminBearerToken.accessToken)
        val response = client.get(urlString = "/test/user-uuid")
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = FakeData.adminUser.uuid, actual = response.body<Uuid>().unstamped())

        val malformedSubjectToken = JWT.create()
            .withSubject("not-a-uuid")
            .withAudience(Env.jwtAudience)
            .withIssuer(Env.jwtIssuer)
            .withExpiresAt((now() + 60_000L.milliseconds).toJavaInstant())
            .sign(Algorithm.HMAC512(Env.jwtSecret))

        val malformedClient = createClient(token = malformedSubjectToken)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = malformedClient.get(urlString = "/test/user-uuid").status)
    }

    /** Verifies that getAccess() loads the account when the permission service has no cached entry, and prefers the cache once one is set. */
    @Test
    fun getAccess() = runServerTest {
        installRouting()
        val permissionService = dependency.get().permissionService
        application {
            routing {
                authenticate {
                    get("/test/permissions") {
                        val access = call.getAccess(permissionService = permissionService) ?: return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = access.permissions)
                    }
                }
            }
        }

        val client = createClient(token = adminBearerToken.accessToken)
        val fallbackResponse = client.get(urlString = "/test/permissions")
        assertEquals(expected = HttpStatusCode.OK, actual = fallbackResponse.status)
        assertEquals(expected = FakeData.adminAccount.permissions, actual = fallbackResponse.body<Map<EntityType, Permission>>().unstamped())

        val cachedPermissions = mapOf(EntityType.TASK to Permission.READ)
        permissionService.set(userUuid = FakeData.adminUser.uuid, access = UserAccess(permissions = cachedPermissions, deletedAt = null))
        val cachedResponse = client.get(urlString = "/test/permissions")
        assertEquals(expected = HttpStatusCode.OK, actual = cachedResponse.status)
        assertEquals(expected = cachedPermissions, actual = cachedResponse.body<Map<EntityType, Permission>>().unstamped())
    }

    /** Verifies that validatePermission() allows write access, restricts read-only access to read requests, and denies access when there is no permission for the entity type. */
    @Test
    fun validatePermission() = runServerTest {
        installRouting()
        val permissionService = dependency.get().permissionService
        application {
            routing {
                authenticate {
                    get("/test/validate-write") {
                        if (!call.validatePermission(permissionService = permissionService, entityType = EntityType.TASK, permission = Permission.WRITE)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    get("/test/validate-read") {
                        if (!call.validatePermission(permissionService = permissionService, entityType = EntityType.TASK, permission = Permission.READ)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    get("/test/validate-notification-write") {
                        if (!call.validatePermission(permissionService = permissionService, entityType = EntityType.NOTIFICATION, permission = Permission.WRITE)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                }
            }
        }

        // FakeData.account only has TASK -> READ, and no permission at all for NOTIFICATION.
        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.get(urlString = "/test/validate-write").status)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.get(urlString = "/test/validate-read").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.get(urlString = "/test/validate-notification-write").status)

        // FakeData.adminAccount has WRITE for every entity type.
        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.get(urlString = "/test/validate-write").status)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.get(urlString = "/test/validate-read").status)
    }

    /** Verifies that a permission downgrade still applies to the account's existing access token after the permission cache is lost. */
    @Test
    fun validatePermissionKeepsDowngradeAfterCacheLoss() = runServerTest {
        ServerFlags.set { it.copy(users = true) }
        installRouting()
        val permissionService = dependency.get().permissionService
        val adminUserUrl = "${URL.Users.path}/${FakeData.adminUser.uuid}"

        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.get(urlString = adminUserUrl).status)

        val adminClient = createClient(token = adminBearerToken.accessToken)
        val downgraded = FakeData.account.copy(permissions = FakeData.account.permissions - EntityType.USER)
        val upsert = adminClient.post(urlString = URL.Accounts.path) {
            contentType(type = ContentType.Application.Json)
            setBody(body = downgraded)
        }
        assertEquals(expected = HttpStatusCode.OK, actual = upsert.status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.get(urlString = adminUserUrl).status)

        permissionService.stop()
        permissionService.start()

        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.get(urlString = adminUserUrl).status)
    }

    /**
     * Verifies that a deleted account is confined to draining what it already queued: a write created before the deletion is let through, even one only checked against a read permission, while a write created after it, a read, and a write that carries no creation time at all are all refused.
     */
    @Test
    fun validatePermissionDeletedUser() = runServerTest {
        installRouting()
        val permissionService = dependency.get().permissionService
        application {
            routing {
                authenticate {
                    get("/test/deleted-read") {
                        if (!call.validatePermission(permissionService = permissionService, entityType = EntityType.TASK, permission = Permission.READ)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    post("/test/deleted-write") {
                        if (!call.validatePermission(permissionService = permissionService, entityType = EntityType.TASK, permission = Permission.WRITE)) return@post
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    post("/test/deleted-read-write") {
                        if (!call.validatePermission(permissionService = permissionService, entityType = EntityType.TASK, permission = Permission.READ)) return@post
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                }
            }
        }

        // The admin has WRITE everywhere, so only the deleted state can narrow it here.
        val deletedAt = now()
        permissionService.set(
            userUuid = FakeData.adminUser.uuid,
            access = UserAccess(permissions = FakeData.adminAccount.permissions, deletedAt = deletedAt)
        )
        val client = createClient(token = adminBearerToken.accessToken)
        val before = (deletedAt - 60_000L.milliseconds).toString()
        val after = (deletedAt + 60_000L.milliseconds).toString()

        // Work the user queued while still authorized, which is what keeping the session alive is for.
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = client.post(urlString = "/test/deleted-write") { header(Header.RequestUtc.header, before) }.status
        )
        // A write a route only guards with a read permission drains the same way.
        assertEquals(
            expected = HttpStatusCode.OK,
            actual = client.post(urlString = "/test/deleted-read-write") { header(Header.RequestUtc.header, before) }.status
        )
        // Work created after the account went is not the user's to write.
        assertEquals(
            expected = HttpStatusCode.Forbidden,
            actual = client.post(urlString = "/test/deleted-write") { header(Header.RequestUtc.header, after) }.status
        )
        // Reads are refused outright: a deleted account has no business pulling current data, and no queued work is lost by failing a fetch.
        assertEquals(
            expected = HttpStatusCode.Forbidden,
            actual = client.get(urlString = "/test/deleted-read") { header(Header.RequestUtc.header, before) }.status
        )
        // Without a creation time there is nothing to show the work predates the deletion, so it is refused rather than assumed.
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(urlString = "/test/deleted-write").status)
    }

    /** Verifies that validateActiveOrDraining() lets an active account through without any permission, and confines a deleted one to writes created before the deletion. */
    @Test
    fun validateActiveOrDraining() = runServerTest {
        installRouting()
        val permissionService = dependency.get().permissionService
        application {
            routing {
                authenticate {
                    get("/test/draining-read") {
                        if (!call.validateActiveOrDraining(permissionService = permissionService)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    post("/test/draining-write") {
                        if (!call.validateActiveOrDraining(permissionService = permissionService)) return@post
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                }
            }
        }

        // The user has no permission at all, so only the deleted state can refuse it here.
        permissionService.set(userUuid = FakeData.user.uuid, access = UserAccess(permissions = emptyMap(), deletedAt = null))
        val client = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = client.get(urlString = "/test/draining-read").status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(urlString = "/test/draining-write").status)

        val deletedAt = now()
        permissionService.set(userUuid = FakeData.user.uuid, access = UserAccess(permissions = emptyMap(), deletedAt = deletedAt))
        val before = (deletedAt - 60_000L.milliseconds).toString()
        val after = (deletedAt + 60_000L.milliseconds).toString()

        assertEquals(
            expected = HttpStatusCode.OK,
            actual = client.post(urlString = "/test/draining-write") { header(Header.RequestUtc.header, before) }.status
        )
        assertEquals(
            expected = HttpStatusCode.Forbidden,
            actual = client.post(urlString = "/test/draining-write") { header(Header.RequestUtc.header, after) }.status
        )
        assertEquals(
            expected = HttpStatusCode.Forbidden,
            actual = client.get(urlString = "/test/draining-read") { header(Header.RequestUtc.header, before) }.status
        )
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(urlString = "/test/draining-write").status)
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

        val client = createClient(token = null)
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
