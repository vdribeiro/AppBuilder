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
import com.app.builder.data.http.Header
import com.app.builder.data.http.URL
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.Permissions
import com.app.builder.domain.permission.UserAccess
import com.app.builder.domain.permission.fullPermissions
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
        assertEquals(expected = FakeData.adminAccount.permissions, actual = fallbackResponse.body<Permissions>().unstamped())

        val cachedPermissions = mapOf(PermissionType.TASK to PermissionType.TASK.readOnly)
        permissionService.set(userUuid = FakeData.adminUser.uuid, access = UserAccess(permissions = cachedPermissions, deletedAt = null))
        val cachedResponse = client.get(urlString = "/test/permissions")
        assertEquals(expected = HttpStatusCode.OK, actual = cachedResponse.status)
        assertEquals(expected = cachedPermissions, actual = cachedResponse.body<Permissions>().unstamped())
    }

    /** Verifies that validatePermission() allows every action to an account granted all of them, only the read action to a read-only account, and no action on a permission type the account is granted nothing on. */
    @Test
    fun validatePermission() = runServerTest {
        installRouting()
        val permissionService = dependency.get().permissionService
        application {
            routing {
                authenticate {
                    get("/test/validate-edit") {
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TASK, action = PermissionAction.EDIT)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    get("/test/validate-read") {
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TASK, action = PermissionAction.READ)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    get("/test/validate-push-send") {
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.PUSH, action = PermissionAction.SEND)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                }
            }
        }

        // FakeData.account only reads tasks, and is granted nothing on PUSH.
        val userClient = createClient(token = bearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.get(urlString = "/test/validate-edit").status)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.get(urlString = "/test/validate-read").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.get(urlString = "/test/validate-push-send").status)

        // FakeData.adminAccount is granted every action of every permission type.
        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.get(urlString = "/test/validate-edit").status)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.get(urlString = "/test/validate-read").status)
    }

    /** Verifies that validatePermission() allows an action granted on the own rows only for a row that is the user's own, and an action granted on every row for any row. */
    @Test
    fun validatePermissionScope() = runServerTest {
        installRouting()
        val permissionService = dependency.get().permissionService
        application {
            routing {
                authenticate {
                    listOf(PermissionAction.READ, PermissionAction.EDIT, PermissionAction.DELETE).forEach { action ->
                        get("/test/scope/$action/mine") {
                            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TIME_PUNCH, action = action, mine = true)) return@get
                            call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                        }
                        get("/test/scope/$action/all") {
                            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TIME_PUNCH, action = action)) return@get
                            call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                        }
                    }
                }
            }
        }

        val permissions = mapOf(PermissionType.TIME_PUNCH to mapOf(PermissionAction.READ to PermissionScope.ALL, PermissionAction.EDIT to PermissionScope.MINE))
        permissionService.set(userUuid = FakeData.user.uuid, access = UserAccess(permissions = permissions, deletedAt = null))
        val client = createClient(token = bearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.OK, actual = client.get(urlString = "/test/scope/READ/mine").status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.get(urlString = "/test/scope/READ/all").status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.get(urlString = "/test/scope/EDIT/mine").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.get(urlString = "/test/scope/EDIT/all").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.get(urlString = "/test/scope/DELETE/mine").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.get(urlString = "/test/scope/DELETE/all").status)
    }

    /** Verifies that getReadScope() gives the scope the read action is granted in, the own rows to a user granted none on a route whose own rows are always read, and answers 403 to any other user granted none and to a deleted account. */
    @Test
    fun getReadScope() = runServerTest {
        installRouting()
        val permissionService = dependency.get().permissionService
        application {
            routing {
                authenticate {
                    get("/test/read-scope") {
                        val scope = call.getReadScope(permissionService = permissionService, permissionType = PermissionType.TIME_PUNCH) ?: return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = scope)
                    }
                    get("/test/read-scope-own") {
                        val scope = call.getReadScope(permissionService = permissionService, permissionType = PermissionType.TIME_PUNCH, own = true) ?: return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = scope)
                    }
                }
            }
        }
        val client = createClient(token = bearerToken.accessToken)

        PermissionScope.entries.forEach {
            val permissions = mapOf(PermissionType.TIME_PUNCH to mapOf(PermissionAction.READ to it))
            permissionService.set(userUuid = FakeData.user.uuid, access = UserAccess(permissions = permissions, deletedAt = null))
            assertEquals(expected = it, actual = client.get(urlString = "/test/read-scope").body<PermissionScope>())
            assertEquals(expected = it, actual = client.get(urlString = "/test/read-scope-own").body<PermissionScope>())
        }

        val writeOnly = mapOf(PermissionType.TIME_PUNCH to mapOf(PermissionAction.CREATE to PermissionScope.ALL))
        permissionService.set(userUuid = FakeData.user.uuid, access = UserAccess(permissions = writeOnly, deletedAt = null))
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.get(urlString = "/test/read-scope").status)
        assertEquals(expected = PermissionScope.MINE, actual = client.get(urlString = "/test/read-scope-own").body<PermissionScope>())

        permissionService.set(userUuid = FakeData.user.uuid, access = UserAccess(permissions = fullPermissions, deletedAt = now()))
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.get(urlString = "/test/read-scope").status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.get(urlString = "/test/read-scope-own").status)
    }

    /** Verifies that validateWrite() takes the creation for a row that is not stored or is written again unchanged, the deletion for a row that becomes deleted, and the edition for any other write, a restored row included. */
    @Test
    fun validateWrite() = runServerTest {
        installRouting()
        val permissionService = dependency.get().permissionService
        application {
            routing {
                authenticate {
                    get("/test/write") {
                        val query = call.request.queryParameters
                        val authorized = call.validateWrite(
                            permissionService = permissionService,
                            permissionType = PermissionType.TASK,
                            stored = query["stored"] == "true",
                            unchanged = query["unchanged"] == "true",
                            storedDeleted = query["storedDeleted"] == "true",
                            deleted = query["deleted"] == "true"
                        )
                        if (!authorized) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                }
            }
        }
        val client = createClient(token = bearerToken.accessToken)
        val writes = mapOf(
            "stored=false" to PermissionAction.CREATE,
            "stored=false&deleted=true" to PermissionAction.CREATE,
            "stored=true&unchanged=true" to PermissionAction.CREATE,
            "stored=true" to PermissionAction.EDIT,
            "stored=true&deleted=true" to PermissionAction.DELETE,
            "stored=true&storedDeleted=true&deleted=true" to PermissionAction.EDIT,
            "stored=true&storedDeleted=true" to PermissionAction.EDIT
        )

        listOf(PermissionAction.CREATE, PermissionAction.EDIT, PermissionAction.DELETE).forEach { granted ->
            permissionService.set(userUuid = FakeData.user.uuid, access = UserAccess(permissions = mapOf(PermissionType.TASK to mapOf(granted to PermissionScope.ALL)), deletedAt = null))
            writes.forEach { [query, action] ->
                val expected = if (action == granted) HttpStatusCode.OK else HttpStatusCode.Forbidden
                assertEquals(expected = expected, actual = client.get(urlString = "/test/write?$query").status, message = "$granted $query")
            }
        }
    }

    /** Verifies that a permission downgrade still applies to the account's existing access token after the permission cache is lost. */
    @Test
    fun validatePermissionKeepsDowngradeAfterCacheLoss() = runServerTest {
        ServerFlags.set { it.copy(users = true, accounts = true) }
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
     * Verifies that a deleted account can only send the writes it made before it was deleted: a write created before the deletion is let through, even one only checked against the read action, while a write created after it, a read, and a write that carries no creation time at all are all refused.
     */
    @Test
    fun validatePermissionDeletedUser() = runServerTest {
        installRouting()
        val permissionService = dependency.get().permissionService
        application {
            routing {
                authenticate {
                    get("/test/deleted-read") {
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TASK, action = PermissionAction.READ)) return@get
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    post("/test/deleted-write") {
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TASK, action = PermissionAction.EDIT)) return@post
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                    post("/test/deleted-read-write") {
                        if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.TASK, action = PermissionAction.READ)) return@post
                        call.respondSafely(status = HttpStatusCode.OK, message = "authorized")
                    }
                }
            }
        }

        // The admin is granted every action, so only the deleted state can narrow it here.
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
        // A write that a route only checks against the read action is accepted in the same way.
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

    /** Verifies that validateActiveOrDraining() lets an active account through without any permission, and accepts from a deleted one only the writes created before the deletion. */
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
