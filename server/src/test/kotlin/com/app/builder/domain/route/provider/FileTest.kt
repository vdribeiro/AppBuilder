package com.app.builder.domain.route.provider

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds
import kotlin.uuid.Uuid
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.forms.MultiPartFormDataContent
import io.ktor.client.request.forms.formData
import io.ktor.client.request.header
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsBytes
import io.ktor.http.ContentDisposition
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.contentType
import io.ktor.http.headersOf
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.now
import com.app.builder.core.security.hash
import com.app.builder.core.security.uuid
import com.app.builder.data.http.Header
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.post
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionScope
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.usecase.notification.getEntityNotifications
import com.app.builder.domain.usecase.registry.getAllRegistries
import com.app.builder.test.FakeData
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped
import io.ktor.client.request.get as ktorGet
import io.ktor.client.request.post as ktorPost

class FileTest: TestCase() {

    override suspend fun beforeTest() {
        super.beforeTest()
        ServerFlags.set { it.copy(files = true) }
    }

    /** The permissions of an account that creates, edits and deletes only its own files, and reads them and the public ones. */
    private val ownFilePermissions = mapOf(PermissionType.FILE to PermissionType.FILE.full.mapValues { PermissionScope.MINE })

    /** A file owned by the admin user, with the checksum and the size of the content sent by [upload]. */
    private val adminFile get() = FileMetadata(name = "notes.txt", contentType = "text/plain", checksum = hash(content = "content"), size = 7L, userUuid = FakeData.adminUser.uuid)

    /** Verifies that a file is created with its content in one request, recorded once in the registry, and then downloaded with its name and media type. */
    @Test
    fun uploadAndDownload() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val file = adminFile.copy(name = "résumé.txt", checksum = hash(content = "file content"))
        val content = "file content".encodeToByteArray()

        val response = client.upload(file = file.copy(size = 1L), content = "file content")
        val stored = file.copy(size = content.size.toLong())
        assertEquals(expected = HttpStatusCode.OK, actual = response.status)
        assertEquals(expected = stored, actual = response.body<FileMetadata>())
        assertEquals(expected = stored, actual = client.ktorGet(urlString = "${URL.Files.path}/${file.uuid}").body<FileMetadata>().unstamped())

        val download = client.download(uuid = file.uuid)
        assertEquals(expected = HttpStatusCode.OK, actual = download.status)
        assertEquals(expected = ContentType.Text.Plain, actual = download.contentType()?.withoutParameters())
        val disposition = ContentDisposition.parse(value = download.headers[HttpHeaders.ContentDisposition].orEmpty())
        assertEquals(expected = "utf-8''r%C3%A9sum%C3%A9.txt", actual = disposition.parameter(name = ContentDisposition.Parameters.FileNameAsterisk))
        assertContentEquals(expected = content, actual = download.bodyAsBytes())

        assertEquals(
            expected = listOf(element = Registry.Change.CREATED),
            actual = dependency.get().useCases.registryUseCases.getAllRegistries().filter { it.entityType == EntityType.FILE && it.entityUuid == file.uuid }.map { it.change }
        )
    }

    /** Verifies that an unknown file is not found, and that invalid metadata, alone or with content, missing content and content not matching the checksum are rejected, leaving no file. */
    @Test
    fun invalidRequests() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val request = HttpRequest(url = URL.Files)
        val file = adminFile

        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = request, body = "invalid body").status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.uploadParts(metadata = "invalid body").status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.ktorPost(urlString = URL.Files.path) { setBody(body = MultiPartFormDataContent(parts = emptyList())) }.status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.post(request = request, body = file).status)
        assertEquals(expected = HttpStatusCode.BadRequest, actual = client.upload(file = file, content = "other content").status)

        assertEquals(expected = HttpStatusCode.NotFound, actual = client.ktorGet(urlString = "${URL.Files.path}/${file.uuid}").status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = client.download(uuid = file.uuid).status)
    }

    /** Verifies that reading a file needs the file read permission, and that writing it, with or without its content, needs more than that. */
    @Test
    fun permissions() = runServerTest {
        installRouting()
        val request = HttpRequest(url = URL.Files)
        val file = adminFile
        val adminClient = createClient(token = adminBearerToken.accessToken)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.upload(file = file).status)

        val noPermission = createClient(token = seedUser(registrationForm = FakeData.registrationForm(username = "no_files", permissions = emptyMap())).bearer.accessToken)
        val reader = createClient(token = seedUser(registrationForm = FakeData.registrationForm(username = "file_reader", permissions = mapOf(PermissionType.FILE to PermissionType.FILE.readOnly))).bearer.accessToken)
        listOf(noPermission to HttpStatusCode.Forbidden, reader to HttpStatusCode.OK).forEach { [client, status] ->
            assertEquals(expected = status, actual = client.get(request = request).status)
            assertEquals(expected = status, actual = client.ktorGet(urlString = "${URL.Files.path}/${file.uuid}").status)
            assertEquals(expected = status, actual = client.download(uuid = file.uuid).status)
            assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = request, body = file.copy(name = "renamed.txt")).status)
            assertEquals(expected = HttpStatusCode.Forbidden, actual = client.upload(file = adminFile).status)
        }
        assertEquals(expected = HttpStatusCode.Unauthorized, actual = createClient(token = null).get(request = request).status)
    }

    /** Verifies that a user reading its own files gets them and the public files of other users, from the list, by UUID and as content, but not their private files. */
    @Test
    fun ownScopeReadsOwnAndPublicFiles() = runServerTest {
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val userAuth = seedUser(registrationForm = FakeData.registrationForm(username = "own_file_user", permissions = ownFilePermissions))
        val userClient = createClient(token = userAuth.bearer.accessToken)
        val request = HttpRequest(url = URL.Files)

        val privateFile = adminFile.copy(name = "private.txt")
        val publicFile = adminFile.copy(name = "public.txt", public = true)
        val ownFile = FileMetadata(name = "own.txt", checksum = hash(content = "content"), size = 7L, userUuid = userAuth.user.uuid)
        listOf(adminClient to privateFile, adminClient to publicFile, userClient to ownFile).forEach { [client, file] ->
            assertEquals(expected = HttpStatusCode.OK, actual = client.upload(file = file).status)
        }

        assertEquals(expected = setOf(publicFile, ownFile), actual = userClient.get(request = request).body<List<FileMetadata>>().unstamped().toSet())
        assertEquals(expected = setOf(privateFile, publicFile, ownFile), actual = adminClient.get(request = request).body<List<FileMetadata>>().unstamped().toSet())
        listOf(publicFile to HttpStatusCode.OK, ownFile to HttpStatusCode.OK, privateFile to HttpStatusCode.Forbidden).forEach { [file, status] ->
            assertEquals(expected = status, actual = userClient.ktorGet(urlString = "${URL.Files.path}/${file.uuid}").status, message = file.name)
            assertEquals(expected = status, actual = userClient.download(uuid = file.uuid).status, message = file.name)
        }
    }

    /** Verifies that a user writing its own files creates, shares, deletes and restores them, but can't give one to another user, create one for another user, nor change, take, delete or replace a public file of another user. */
    @Test
    fun ownScopeWritesOnlyOwnFiles() = runServerTest {
        installRouting()
        val adminClient = createClient(token = adminBearerToken.accessToken)
        val userAuth = seedUser(registrationForm = FakeData.registrationForm(username = "own_file_user", permissions = ownFilePermissions))
        val userClient = createClient(token = userAuth.bearer.accessToken)
        val request = HttpRequest(url = URL.Files)
        val ownFile = FileMetadata(name = "own.txt", checksum = hash(content = "content"), size = 7L, userUuid = userAuth.user.uuid)

        assertEquals(expected = HttpStatusCode.OK, actual = userClient.upload(file = ownFile).status)
        val shared = ownFile.copy(name = "shared.txt", public = true, modifiedAt = now() + 1.seconds)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.post(request = request, body = shared).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = request, body = shared.copy(userUuid = FakeData.adminUser.uuid)).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.upload(file = adminFile).status)

        val deleted = shared.copy(deletedAt = now(), modifiedAt = now() + 2.seconds)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.post(request = request, body = deleted).status)
        assertEquals(expected = HttpStatusCode.NotFound, actual = userClient.download(uuid = ownFile.uuid).status)
        val restored = deleted.copy(deletedAt = null, modifiedAt = now() + 3.seconds)
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.post(request = request, body = restored).status)
        assertEquals(expected = restored, actual = adminClient.ktorGet(urlString = "${URL.Files.path}/${ownFile.uuid}").body<FileMetadata>().unstamped())
        assertEquals(expected = HttpStatusCode.OK, actual = userClient.download(uuid = ownFile.uuid).status)

        val publicFile = adminFile.copy(public = true)
        assertEquals(expected = HttpStatusCode.OK, actual = adminClient.upload(file = publicFile).status)
        listOf(
            publicFile.copy(name = "renamed.txt"),
            publicFile.copy(userUuid = userAuth.user.uuid),
            publicFile.copy(deletedAt = now())
        ).forEach { assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.post(request = request, body = it).status) }
        assertEquals(expected = HttpStatusCode.Forbidden, actual = userClient.upload(file = publicFile.copy(checksum = hash(content = "other content")), content = "other content").status)
        assertEquals(expected = publicFile, actual = adminClient.ktorGet(urlString = "${URL.Files.path}/${publicFile.uuid}").body<FileMetadata>().unstamped())
    }

    /** Verifies that a user that only creates files can create one and send it again, but can't change its metadata nor replace its content. */
    @Test
    fun creatorSendsAFileAgain() = runServerTest {
        installRouting()
        val creatorAuth = seedUser(registrationForm = FakeData.registrationForm(username = "file_creator", permissions = mapOf(PermissionType.FILE to mapOf(PermissionAction.CREATE to PermissionScope.MINE))))
        val client = createClient(token = creatorAuth.bearer.accessToken)
        val request = HttpRequest(url = URL.Files)
        val file = FileMetadata(name = "notes.txt", checksum = hash(content = "content"), public = true, userUuid = creatorAuth.user.uuid)

        repeat(times = 2) {
            assertEquals(expected = HttpStatusCode.OK, actual = client.upload(file = file).status)
        }
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.post(request = request, body = file.copy(name = "other.txt")).status)
        assertEquals(expected = HttpStatusCode.Forbidden, actual = client.upload(file = file.copy(checksum = hash(content = "other content")), content = "other content").status)
    }

    /** Verifies that listing files pages by the cursor, and answers 410 to a watermark older than the tombstone retention. */
    @Test
    fun getFiles() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val files = listOf(adminFile, adminFile)
        files.forEach { client.upload(file = it) }

        val firstPage = client.get(request = HttpRequest(url = URL.Files, queryMap = mapOf(Query.PageSize to "1"))).body<List<FileMetadata>>()
        val secondPage = client.get(
            request = HttpRequest(
                url = URL.Files,
                queryMap = mapOf(
                    Query.PageSize to "1",
                    Query.CursorUtc to firstPage.single().receivedAt.toString(),
                    Query.CursorUuid to firstPage.single().uuid.toString()
                )
            )
        ).body<List<FileMetadata>>()
        assertEquals(expected = files.toSet(), actual = (firstPage + secondPage).unstamped().toSet())

        val expired = now() - ServerConfigs.value.tombstoneRetention.milliseconds - 1.minutes
        assertEquals(expected = HttpStatusCode.Gone, actual = client.get(request = HttpRequest(url = URL.Files, queryMap = mapOf(Query.LastSyncUtc to expired.toString()))).status)
    }

    /** Verifies that the content of a file follows [ServerConfigs.maxFileSize], and a file without content [ServerConfigs.maxBodySize]. */
    @Test
    fun uploadFollowsMaxFileSize() = runServerTest {
        installRouting()
        val client = createClient(token = adminBearerToken.accessToken)
        val content = "a".repeat(n = 1_024)
        val file = adminFile.copy(checksum = hash(content = content))
        ServerConfigs.set { it.copy(maxBodySize = 4_096L, maxFileSize = 1_024L) }

        assertEquals(expected = HttpStatusCode.PayloadTooLarge, actual = client.upload(file = file.copy(checksum = hash(content = "${content}a")), content = "${content}a").status)
        assertEquals(expected = HttpStatusCode.PayloadTooLarge, actual = client.upload(file = file, content = "a".repeat(n = 8_192)).status)
        assertEquals(expected = HttpStatusCode.OK, actual = client.upload(file = file, content = content).status)

        ServerConfigs.set { it.copy(maxBodySize = 8L) }
        assertEquals(expected = HttpStatusCode.PayloadTooLarge, actual = client.post(request = HttpRequest(url = URL.Files), body = file).status)
    }

    /** Verifies that upserting a file saves a notification for its owner and for the user that made the change, whose notification carries its device, and for no other user that reads only its own files. */
    @Test
    fun upsertFileNotifiesItsOwner() = runServerTest {
        ServerFlags.set { it.copy(pushSocket = true) }
        installRouting()
        val deviceUuid = uuid()
        val notificationsUseCases = dependency.get().useCases.notificationsUseCases
        val owner = seedUser(registrationForm = FakeData.registrationForm(username = "file_owner", permissions = ownFilePermissions))
        val other = seedUser(registrationForm = FakeData.registrationForm(username = "other_file_user", permissions = ownFilePermissions))

        val client = createClient(token = adminBearerToken.accessToken)
        val request = HttpRequest(url = URL.Files, headerMap = mapOf(Header.DeviceUuid to deviceUuid.toString()))
        assertEquals(expected = HttpStatusCode.OK, actual = client.upload(file = adminFile.copy(userUuid = owner.user.uuid), headerMap = request.headerMap).status)

        assertEquals(expected = 1, actual = notificationsUseCases.getEntityNotifications(userUuid = owner.user.uuid, entityType = EntityType.FILE).size)
        assertEquals(expected = deviceUuid, actual = notificationsUseCases.getEntityNotifications(userUuid = FakeData.adminUser.uuid, entityType = EntityType.FILE).single().authorDeviceUuid)
        assertTrue(actual = notificationsUseCases.getEntityNotifications(userUuid = other.user.uuid, entityType = EntityType.FILE).isEmpty())
    }

    /** Verifies that the file routes are not served while the files flag is off. */
    @Test
    fun flagOff() = runServerTest {
        installRouting()
        ServerFlags.set { it.copy(files = false) }
        val client = createClient(token = adminBearerToken.accessToken)

        assertEquals(expected = HttpStatusCode.NotFound, actual = client.get(request = HttpRequest(url = URL.Files)).status)
    }

    /**
     * Sends a file with its content.
     *
     * @param file The file.
     * @param content The content of the file.
     * @param headerMap The headers of the request.
     * @return The response of the upload.
     */
    private suspend fun HttpClient.upload(file: FileMetadata, content: String = "content", headerMap: Map<Header, String> = emptyMap()): HttpResponse =
        uploadParts(metadata = encode(value = file).orEmpty(), content = content, headerMap = headerMap)

    /**
     * Sends the two parts of a file.
     *
     * @param metadata The part of the metadata.
     * @param content The part of the content.
     * @param headerMap The headers of the request.
     * @return The response of the upload.
     */
    private suspend fun HttpClient.uploadParts(metadata: String, content: String = "content", headerMap: Map<Header, String> = emptyMap()): HttpResponse =
        ktorPost(urlString = URL.Files.path) {
            headerMap.forEach { [key, value] -> header(key = key.header, value = value) }
            setBody(body = MultiPartFormDataContent(parts = formData {
                append(key = "metadata", value = metadata)
                append(key = "content", value = content.encodeToByteArray(), headers = headersOf(name = HttpHeaders.ContentDisposition, value = "filename=\"content\""))
            }))
        }

    /**
     * Downloads the content of a file.
     *
     * @param uuid The file's unique identifier.
     * @return The response of the download.
     */
    private suspend fun HttpClient.download(uuid: Uuid): HttpResponse = ktorGet(urlString = "${URL.Files.path}/$uuid/content")
}
