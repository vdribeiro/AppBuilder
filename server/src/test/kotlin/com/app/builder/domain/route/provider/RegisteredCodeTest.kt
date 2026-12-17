package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.ktor.client.call.body
import io.ktor.http.HttpStatusCode
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.security.uuid
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.post
import com.app.builder.domain.EntityType
import com.app.builder.domain.permission.Permission
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet

class RegisteredCodeTest: TestCase() {

    /** A registered code that opens a building. */
    private val registeredCode = FakeData.registeredCode

    /** The request listing every registered code. */
    private val listRequest = HttpRequest(url = URL.RegisteredCodes, queryMap = mapOf(Query.LastSyncUtc to "1970-01-01T00:00:00Z"))

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(registeredCodes = true) }
    }

    /** Verifies that the registered code routes are not served while their flag is off. */
    @Test
    fun routesOffWithoutFlag() = runServerTest {
        ServerFlags.set { it.copy(registeredCodes = false) }
        installRouting()

        val client = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.get(request = listRequest).status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.post(request = HttpRequest(url = URL.RegisteredCodes), body = registeredCode).status)
    }

    /** Verifies that reading registered codes requires authentication and no permission, and reflects previously posted registered codes, in the list and by UUID. */
    @Test
    fun getRegisteredCodes() = runServerTest {
        installRouting()
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = createClient(token = null).get(request = listRequest).status)

        val admin = createClient(token = adminBearerToken.accessToken)
        assertTrue(actual = admin.get(request = listRequest).body<List<RegisteredCode>>().isEmpty())
        assertEquals(expected = HttpStatusCode.OK, actual = admin.post(request = HttpRequest(url = URL.RegisteredCodes), body = registeredCode).status)

        val reader = createClient(token = seedUser(registrationForm = FakeData.registrationForm(username = "registered_code_reader", permissions = emptyMap())).bearer.accessToken)
        assertEquals(expected = listOf(registeredCode), actual = reader.get(request = listRequest).body<List<RegisteredCode>>().unstamped())

        assertEquals(expected = HttpStatusCode.BadRequest, actual = reader.ktorGet(urlString = "${URL.RegisteredCodes.path}/not-a-uuid").status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = reader.ktorGet(urlString = "${URL.RegisteredCodes.path}/${uuid()}").status)
        val item = reader.ktorGet(urlString = "${URL.RegisteredCodes.path}/${registeredCode.uuid}")
        assertEquals(expected = HttpStatusCode.OK, actual = item.status)
        assertEquals(expected = registeredCode, actual = item.body<RegisteredCode>().unstamped())
    }

    /** Verifies that writing a registered code requires the NFC write permission, and the account write permission too when it logs in to an account, and rejects invalid bodies and values. */
    @Test
    fun upsertRegisteredCode() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.RegisteredCodes)
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = createClient(token = null).post(request = request, body = registeredCode).status)

        val reader = createClient(token = seedUser(registrationForm = FakeData.registrationForm(username = "registered_code_nfc_reader", permissions = mapOf(PermissionType.NFC to Permission.READ))).bearer.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = reader.post(request = request, body = registeredCode).status)

        val writer = createClient(token = seedUser(registrationForm = FakeData.registrationForm(username = "registered_code_nfc_writer", permissions = mapOf(PermissionType.NFC to Permission.WRITE))).bearer.accessToken)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = writer.post(request = request, body = "invalid body").status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = writer.post(request = request, body = registeredCode.copy(identifier = " ")).status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = writer.post(request = request, body = registeredCode.copy(latitude = 200.0)).status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = writer.post(request = request, body = registeredCode.copy(longitude = null)).status)

        val response = writer.post(request = request, body = registeredCode)
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = registeredCode, actual = response.body<RegisteredCode>().unstamped())

        val login = RegisteredCode(identifier = "04LOGIN", instruction = RegisteredCode.Instruction.OPEN, entityType = EntityType.ACCOUNT, entityUuid = FakeData.user.uuid)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = writer.post(request = request, body = login).status)
        val accountWriter = createClient(token = seedUser(registrationForm = FakeData.registrationForm(username = "registered_code_account_writer", permissions = mapOf(PermissionType.ACCOUNT to Permission.WRITE))).bearer.accessToken)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = accountWriter.post(request = request, body = login).status)
        val admin = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = admin.post(request = request, body = login).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = writer.post(request = request, body = login.copy(entityUuid = null)).status)
    }

    /** Verifies that registering a code again deletes its earlier registration, and that a registration can be deleted. */
    @Test
    fun registeringAgainReplaces() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val request = HttpRequest(url = URL.RegisteredCodes)
        val replacement = registeredCode.copy(uuid = uuid(), instruction = RegisteredCode.Instruction.CREATE, entityType = EntityType.TIME_PUNCH, entityUuid = null)
        val other = registeredCode.copy(uuid = uuid(), identifier = "04FFEEDDCCBBAA")

        listOf(registeredCode, other, replacement).forEach {
            assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = it).status)
        }

        val rows = client.get(request = listRequest).body<List<RegisteredCode>>().associateBy { it.uuid }
        assertNotNull(actual = rows.getValue(key = registeredCode.uuid).deletedAt)
        assertNull(actual = rows.getValue(key = replacement.uuid).deletedAt)
        assertNull(actual = rows.getValue(key = other.uuid).deletedAt)

        val deleted = replacement.copy(deletedAt = replacement.modifiedAt)
        assertEquals(expected = HttpStatusCode.OK, actual = client.post(request = request, body = deleted).status)
        assertNotNull(actual = client.get(request = listRequest).body<List<RegisteredCode>>().first { it.uuid == replacement.uuid }.deletedAt)
    }
}
