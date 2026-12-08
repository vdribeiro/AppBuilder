package com.app.builder.domain.route

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.time.Duration.Companion.milliseconds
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
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.now
import com.app.builder.core.platform.Env
import com.app.builder.core.security.uuid
import com.app.builder.data.http.Header
import com.app.builder.data.http.URL
import com.app.builder.domain.Permission
import com.app.builder.domain.PermissionType
import com.app.builder.domain.permission.UserAccess
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm

class AccessTest: TestCase() {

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
        assertEquals(expected = FakeData.adminAccount.permissions, actual = fallbackResponse.body<Map<PermissionType, Permission>>().unstamped())

        val cachedPermissions = mapOf(PermissionType.TASK to Permission.READ)
        permissionService.set(userUuid = FakeData.adminUser.uuid, access = UserAccess(permissions = cachedPermissions, deletedAt = null))
        val cachedResponse = client.get(urlString = "/test/permissions")
        assertEquals(expected = HttpStatusCode.OK, actual = cachedResponse.status)
        assertEquals(expected = cachedPermissions, actual = cachedResponse.body<Map<PermissionType, Permission>>().unstamped())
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
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TASK, permission = Permission.WRITE)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    get("/test/validate-read") {
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TASK, permission = Permission.READ)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    get("/test/validate-notification-write") {
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.NOTIFICATION, permission = Permission.WRITE)) return@get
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
        val downgraded = FakeData.account.copy(permissions = FakeData.account.permissions - PermissionType.USER)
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
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TASK, permission = Permission.READ)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    post("/test/deleted-write") {
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TASK, permission = Permission.WRITE)) return@post
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    post("/test/deleted-read-write") {
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TASK, permission = Permission.READ)) return@post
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
        val client = createClient(token = adminBearerToken.accessToken, registryHeaders = false)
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
        val client = createClient(token = bearerToken.accessToken, registryHeaders = false)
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
}
