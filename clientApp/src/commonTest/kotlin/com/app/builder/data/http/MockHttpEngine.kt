package com.app.builder.data.http

import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.MockRequestHandleScope
import io.ktor.client.engine.mock.respond
import io.ktor.client.engine.mock.toByteArray
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.URLProtocol
import io.ktor.http.content.TextContent
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.locale.now
import com.app.builder.core.locale.toInstant
import com.app.builder.core.security.toUuid
import com.app.builder.data.serializer.decode
import com.app.builder.data.serializer.encode
import com.app.builder.domain.account.Account
import com.app.builder.domain.authentication.PasswordChange
import com.app.builder.domain.authentication.PasswordFailure
import com.app.builder.domain.authentication.PinChange
import com.app.builder.domain.authentication.PinFailure
import com.app.builder.domain.authentication.RegistrationForm
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.authentication.TemporaryPasswordChange
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.building.Building
import com.app.builder.domain.buildingequipment.BuildingEquipment
import com.app.builder.domain.buildingmaterial.BuildingMaterial
import com.app.builder.domain.buildinguser.BuildingUser
import com.app.builder.domain.devicelocation.DeviceLocation
import com.app.builder.domain.equipment.Equipment
import com.app.builder.domain.equipmentuser.EquipmentUser
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.material.Material
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.domain.registeredcode.RegisteredCode
import com.app.builder.domain.role.Role
import com.app.builder.domain.task.Task
import com.app.builder.domain.timepunch.TimePunch
import com.app.builder.domain.translation.Translation
import com.app.builder.domain.user.User

/**
 * Creates a platform-specific [MockEngine] instance for test cases.
 *
 * @param mockServer The rows the collection routes answer.
 * @return A [MockEngine] configured for the current target platform.
 */
fun createMockHttpEngine(mockServer: MockServer = MockServer()): MockEngine = TestEngine { request ->
    val path = request.url.encodedPath
    when (request.url.protocol) {
        URLProtocol.WS,
        URLProtocol.WSS -> when {
            path == URL.Push.path -> mockServer.notification?.let { respondWebSocket(pushPayload = it) } ?: notFound(request = request)
            else -> notFound(request = request)
        }

        URLProtocol.HTTP,
        URLProtocol.HTTPS -> when (request.method) {
            HttpMethod.Head -> when (path) {
                URL.Probe.path -> respondMock()
                else -> notFound(request = request)
            }

            HttpMethod.Get -> when {
                request.isExpiredSync() -> respondMock(status = HttpStatusCode.Gone)
                path.isItemOf(url = URL.Accounts) -> respondItem(request = request, rows = mockServer.accounts.map { it.copy(receivedAt = now()) }) { it.userUuid }
                path == URL.Accounts.path -> respondMock(content = encode(value = mockServer.accounts.map { it.copy(receivedAt = now()) }))
                path == URL.Broadcast.path -> mockServer.notification?.let { respondSse(pushPayload = it) } ?: notFound(request = request)
                path == URL.ClientFlags.path -> respondMock(content = encode(value = ClientFlags.value))
                path == URL.ClientConfigs.path -> respondMock(content = encode(value = ClientConfigs.value))
                path == URL.ServerFlags.path -> respondMock(content = encode(value = ServerFlags.value))
                path == URL.ServerConfigs.path -> respondMock(content = encode(value = ServerConfigs.value))
                path == URL.Translations.path -> respondMock(content = encode(value = mockServer.translations))
                path == URL.Registries.path -> respondMock(content = encode(value = mockServer.registries.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.Users) -> respondItem(request = request, rows = mockServer.users.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.Users.path -> respondMock(content = encode(value = mockServer.users.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.Tasks) -> respondItem(request = request, rows = mockServer.tasks.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.Tasks.path -> respondMock(content = encode(value = mockServer.tasks.map { it.copy(receivedAt = now()) }))
                path.isFileContent() -> mockServer.fileContents[path.fileContentUuid()]?.let { respond(content = it) } ?: notFound(request = request)
                path.isItemOf(url = URL.Files) -> respondItem(request = request, rows = mockServer.files.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.Files.path -> respondMock(content = encode(value = mockServer.files.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.DeviceLocations) -> respondItem(request = request, rows = mockServer.deviceLocations.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.DeviceLocations.path -> respondMock(content = encode(value = mockServer.deviceLocations.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.RegisteredCodes) -> respondItem(request = request, rows = mockServer.registeredCodes.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.RegisteredCodes.path -> respondMock(content = encode(value = mockServer.registeredCodes.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.TimePunches) -> respondItem(request = request, rows = mockServer.timePunches.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.TimePunches.path -> respondMock(content = encode(value = mockServer.timePunches.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.Buildings) -> respondItem(request = request, rows = mockServer.buildings.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.Buildings.path -> respondMock(content = encode(value = mockServer.buildings.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.Equipments) -> respondItem(request = request, rows = mockServer.equipments.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.Equipments.path -> respondMock(content = encode(value = mockServer.equipments.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.BuildingEquipments) -> respondItem(request = request, rows = mockServer.buildingEquipments.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.BuildingEquipments.path -> respondMock(content = encode(value = mockServer.buildingEquipments.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.Materials) -> respondItem(request = request, rows = mockServer.materials.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.Materials.path -> respondMock(content = encode(value = mockServer.materials.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.BuildingMaterials) -> respondItem(request = request, rows = mockServer.buildingMaterials.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.BuildingMaterials.path -> respondMock(content = encode(value = mockServer.buildingMaterials.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.BuildingUsers) -> respondItem(request = request, rows = mockServer.buildingUsers.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.BuildingUsers.path -> respondMock(content = encode(value = mockServer.buildingUsers.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.EquipmentUsers) -> respondItem(request = request, rows = mockServer.equipmentUsers.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.EquipmentUsers.path -> respondMock(content = encode(value = mockServer.equipmentUsers.map { it.copy(receivedAt = now()) }))
                path.isItemOf(url = URL.Roles) -> respondItem(request = request, rows = mockServer.roles.map { it.copy(receivedAt = now()) }) { it.uuid }
                path == URL.Roles.path -> respondMock(content = encode(value = mockServer.roles.map { it.copy(receivedAt = now()) }))
                path == URL.NotificationPreferences.path -> respondMock(content = encode(value = mockServer.notificationPreferences))
                else -> notFound(request = request)
            }

            HttpMethod.Post -> when (path) {
                URL.Tickets.path -> respondMock(content = Uuid.NIL.toString())
                URL.Register.path -> {
                    val registrationForm = request.decodeBody<RegistrationForm>() ?: return@TestEngine badRequest(request = request)
                    if (registrationForm.password.length < MIN_PASSWORD_LENGTH) return@TestEngine passwordRefused(failure = PasswordFailure.TooShort(minLength = MIN_PASSWORD_LENGTH))
                    respondMock(content = encode(value = registrationForm.account))
                }

                URL.Accounts.path -> {
                    val account = request.decodeBody<Account>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = account))
                }

                URL.Login.path -> {
                    val credentials = request.decodeBody<UserCredentials>() ?: return@TestEngine badRequest(request = request)
                    val authentication = mockServer.logins[credentials]
                    when {
                        authentication != null -> respondMock(content = encode(value = authentication))
                        credentials.password == TEMPORARY_PASSWORD -> respondMock(status = HttpStatusCode.Conflict)
                        credentials.username == TAG_ONLY_USERNAME -> respondMock(status = HttpStatusCode.MethodNotAllowed)
                        credentials.username == DISABLED_USERNAME -> respondMock(status = HttpStatusCode.Forbidden)
                        credentials.username == RATE_LIMITED_USERNAME -> respondMock(status = HttpStatusCode.TooManyRequests)
                        credentials.username == FAILING_USERNAME -> respondMock(status = HttpStatusCode.InternalServerError)
                        else -> respondMock(status = HttpStatusCode.Unauthorized)
                    }
                }

                URL.TagLogin.path -> {
                    val tagLogin = request.decodeBody<TagLogin>() ?: return@TestEngine badRequest(request = request)
                    val authentication = mockServer.logins.values.firstOrNull { it.user.uuid == tagLogin.userUuid }
                    when {
                        authentication == null -> respondMock(status = HttpStatusCode.Unauthorized)
                        tagLogin.secret == LOCKED_TAG_SECRET -> respondMock(status = HttpStatusCode.TooManyRequests)
                        tagLogin.secret == PIN_TAG_SECRET && tagLogin.pin == null -> pinRefused(failure = PinFailure.Required)
                        tagLogin.secret == PIN_TAG_SECRET && tagLogin.pin != TAG_PIN -> pinRefused(failure = PinFailure.WrongPin(remainingAttempts = 2))
                        tagLogin.secret == PIN_TAG_SECRET || tagLogin.secret == TAG_SECRET -> respondMock(content = encode(value = authentication))
                        else -> respondMock(status = HttpStatusCode.Unauthorized)
                    }
                }

                URL.CreateTag.path -> {
                    val userUuid = request.decodeBody<String>() ?: return@TestEngine badRequest(request = request)
                    if (userUuid == PASSWORD_ONLY_USER_UUID) return@TestEngine respondMock(status = HttpStatusCode.Conflict)
                    respondMock(content = TAG_SECRET)
                }

                URL.ResetPin.path -> {
                    request.decodeBody<String>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = TEMPORARY_PIN)
                }

                URL.RemoveTag.path -> {
                    val userUuid = request.decodeBody<String>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = userUuid))
                }

                URL.Pin.path -> {
                    val pinChange = request.decodeBody<PinChange>() ?: return@TestEngine badRequest(request = request)
                    val authentication = mockServer.logins.values.firstOrNull { it.bearer.refreshToken == pinChange.refreshToken }
                    when {
                        authentication == null || pinChange.currentPin == ENDED_SESSION_CURRENT_PIN -> respondMock(status = HttpStatusCode.Unauthorized)
                        pinChange.currentPin == WRONG_CURRENT_PIN -> pinRefused(failure = PinFailure.WrongPin(remainingAttempts = 2))
                        pinChange.currentPin == LOCKED_CURRENT_PIN -> respondMock(status = HttpStatusCode.TooManyRequests)
                        pinChange.pin == REFUSED_PIN -> pinRefused(failure = PinFailure.Invalid)
                        pinChange.pin == null && pinChange.currentPin == TIER_CURRENT_PIN -> pinRefused(failure = PinFailure.RequiredByTier)
                        else -> respondMock(content = encode(value = authentication.user.uuid.toString()))
                    }
                }

                URL.Logout.path -> respondMock(content = encode(value = "Successful logged out"))
                URL.RefreshTokens.path -> {
                    val refreshToken = request.decodeBody<String>() ?: return@TestEngine badRequest(request = request)
                    val bearer = mockServer.logins.values.map { it.bearer }.firstOrNull { it.refreshToken == refreshToken }
                    when (bearer) {
                        null -> respondMock(status = HttpStatusCode.Unauthorized, content = encode(value = "Invalid or expired refresh token"))
                        else -> respondMock(content = encode(value = bearer))
                    }
                }

                URL.ChangePassword.path -> {
                    val passwordChange = request.decodeBody<PasswordChange>() ?: return@TestEngine badRequest(request = request)
                    if (passwordChange.newPassword.length < MIN_PASSWORD_LENGTH) return@TestEngine passwordRefused(failure = PasswordFailure.TooShort(minLength = MIN_PASSWORD_LENGTH))
                    when (passwordChange.currentPassword) {
                        WRONG_PASSWORD -> return@TestEngine passwordRefused(failure = PasswordFailure.WrongPassword(remainingAttempts = 2))
                        LAST_WRONG_PASSWORD -> return@TestEngine respondMock(status = HttpStatusCode.Unauthorized)
                    }
                    val authentication = mockServer.logins.entries.firstOrNull { [credentials, authentication] ->
                        authentication.bearer.refreshToken == passwordChange.refreshToken && credentials.password == passwordChange.currentPassword
                    }?.value
                    when (authentication) {
                        null -> badRequest(request = request)
                        else -> respondMock(content = encode(value = authentication.user.uuid.toString()))
                    }
                }

                URL.ResetPassword.path -> {
                    request.decodeBody<String>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = TEMPORARY_PASSWORD)
                }

                URL.SetPassword.path -> {
                    val change = request.decodeBody<TemporaryPasswordChange>() ?: return@TestEngine badRequest(request = request)
                    when {
                        change.temporaryPassword != TEMPORARY_PASSWORD -> respondMock(status = HttpStatusCode.Unauthorized)
                        change.newPassword.length < MIN_PASSWORD_LENGTH -> passwordRefused(failure = PasswordFailure.TooShort(minLength = MIN_PASSWORD_LENGTH))
                        else -> mockServer.logins.entries.firstOrNull { it.key.username == change.username }
                            ?.let { respondMock(content = encode(value = it.value.user.uuid.toString())) }
                            ?: respondMock(status = HttpStatusCode.Unauthorized)
                    }
                }

                URL.ClientFlags.path -> {
                    val clientFlags = request.decodeBody<ClientFlags>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = clientFlags))
                }

                URL.ClientConfigs.path -> {
                    val clientConfigs = request.decodeBody<ClientConfigs>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = clientConfigs))
                }

                URL.ServerFlags.path -> {
                    val serverFlags = request.decodeBody<ServerFlags>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = serverFlags))
                }

                URL.ServerConfigs.path -> {
                    val serverConfigs = request.decodeBody<ServerConfigs>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = serverConfigs))
                }

                URL.Translations.path -> {
                    val translation = request.decodeBody<Translation>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = translation))
                }

                URL.Push.path -> respondMock(content = encode(value = "sent"))
                URL.Broadcast.path -> respondMock(content = encode(value = "sent"))
                URL.BroadcastSubscribe.path -> respondMock(content = encode(value = "sent"))
                URL.NotificationPreferences.path -> {
                    val preference = request.decodeBody<NotificationPreference>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = preference))
                }

                URL.Tasks.path -> {
                    val task = request.decodeBody<Task>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = task))
                }

                URL.Files.path -> {
                    val [file, content] = request.decodeFile() ?: return@TestEngine badRequest(request = request)
                    content?.let { mockServer.fileContents += file.uuid to it }
                    respondMock(content = encode(value = if (content != null) file.copy(size = content.size.toLong()) else file))
                }

                URL.DeviceLocations.path -> {
                    val deviceLocation = request.decodeBody<DeviceLocation>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = deviceLocation))
                }

                URL.RegisteredCodes.path -> {
                    val registeredCode = request.decodeBody<RegisteredCode>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = registeredCode))
                }

                URL.TimePunches.path -> {
                    val timePunch = request.decodeBody<TimePunch>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = timePunch))
                }

                URL.Equipments.path -> {
                    val equipment = request.decodeBody<Equipment>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = equipment))
                }

                URL.BuildingEquipments.path -> {
                    val buildingEquipment = request.decodeBody<BuildingEquipment>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = buildingEquipment))
                }

                URL.Materials.path -> {
                    val material = request.decodeBody<Material>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = material))
                }

                URL.BuildingMaterials.path -> {
                    val buildingMaterial = request.decodeBody<BuildingMaterial>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = buildingMaterial))
                }

                URL.Roles.path -> {
                    val role = request.decodeBody<Role>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = role))
                }

                URL.BuildingUsers.path -> {
                    val buildingUser = request.decodeBody<BuildingUser>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = buildingUser))
                }

                URL.EquipmentUsers.path -> {
                    val equipmentUser = request.decodeBody<EquipmentUser>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = equipmentUser))
                }

                URL.Buildings.path -> {
                    val building = request.decodeBody<Building>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = building))
                }

                URL.Users.path -> {
                    val user = request.decodeBody<User>() ?: return@TestEngine badRequest(request = request)
                    respondMock(content = encode(value = user))
                }

                else -> notFound(request = request)
            }

            else -> badRequest(request = request)
        }

        else -> notFound(request = request)
    }
}

/**
 * Decodes the JSON-serialized request body into [T].
 *
 * @return The decoded body, or null if the body is not JSON text or fails to decode.
 */
private inline fun <reified T> HttpRequestData.decodeBody(): T? = (body as? TextContent)?.text?.let { decode<T>(value = it) }

/**
 * Decodes the file of this request, sent alone as JSON or followed by its content in a multipart body. The content must be text.
 *
 * @receiver The request.
 * @return The file and its content, which is `null` when it was not sent, or `null` when the file fails to decode.
 */
private suspend fun HttpRequestData.decodeFile(): Pair<FileMetadata, ByteArray?>? {
    val boundary = body.contentType?.parameter(name = "boundary") ?: return decodeBody<FileMetadata>()?.let { it to null }
    val [metadata, content] = body.toByteArray()
        .decodeToString()
        .split("--$boundary")
        .drop(n = 1)
        .map { it.substringAfter(delimiter = "\r\n\r\n").removeSuffix(suffix = "\r\n") }
    return decode<FileMetadata>(value = metadata)?.let { it to content.encodeToByteArray() }
}

/**
 * Checks whether this path is the content of a file.
 *
 * @receiver The path of a request.
 * @return `true` if the path addresses the content of a file.
 */
private fun String.isFileContent(): Boolean = endsWith(suffix = "/content") && removeSuffix(suffix = "/content").isItemOf(url = URL.Files)

/**
 * Gets the UUID of the file whose content this path addresses.
 *
 * @receiver The path of a request.
 * @return The UUID, or `null` when the path has none.
 */
private fun String.fileContentUuid(): Uuid? = removeSuffix(suffix = "/content").substringAfterLast(delimiter = '/').toUuid()

/**
 * Checks whether this request asks for a delta sync from a watermark older than [ServerConfigs.tombstoneRetention], which the server refuses with 410 Gone.
 *
 * @receiver The request.
 * @return `true` if the watermark is older than the tombstone retention.
 */
private fun HttpRequestData.isExpiredSync(): Boolean {
    val lastSyncUtc = url.parameters[Query.LastSyncUtc.parameter]?.toInstant() ?: return false
    return lastSyncUtc < now() - ServerConfigs.value.tombstoneRetention.milliseconds
}

/** The minimum password length the mock server accepts. */
private const val MIN_PASSWORD_LENGTH = 10

/** A current password the mock server refuses as wrong, with attempts left. */
private const val WRONG_PASSWORD = "wrong_password"

/** A current password the mock server answers by ending the session. */
private const val LAST_WRONG_PASSWORD = "last_wrong_password"

/** The temporary password the mock server sets on a password reset, and answers a login with by asking for its replacement. */
internal const val TEMPORARY_PASSWORD = "temporary_password"

/** The UUID of a user the mock server creates no tag secret for, as its account can't log in with a tag. */
internal const val PASSWORD_ONLY_USER_UUID = "00000000-0000-4000-8000-00000000abcd"

/** The tag secret the mock server creates, and logs in without a PIN. */
internal const val TAG_SECRET = "tag_secret"

/** A tag secret the mock server only logs in with [TAG_PIN]. */
internal const val PIN_TAG_SECRET = "pin_tag_secret"

/** The PIN the mock server logs [PIN_TAG_SECRET] in with. */
internal const val TAG_PIN = "123456"

/** The temporary PIN the mock server sets on a PIN reset. */
internal const val TEMPORARY_PIN = "246810"

/** A current PIN the mock server refuses as wrong, with attempts left. */
internal const val WRONG_CURRENT_PIN = "000000"

/** A current PIN the mock server answers as locked after too many wrong PINs. */
internal const val LOCKED_CURRENT_PIN = "111111"

/** A username the mock server answers as an account that can't log in with a password. */
internal const val TAG_ONLY_USERNAME = "tag_only_user"

/** A PIN the mock server refuses as invalid. */
internal const val REFUSED_PIN = "999999"

/** A current PIN the mock server answers the removal of a PIN with by refusing it as required by the minimum tier of the account. */
internal const val TIER_CURRENT_PIN = "333333"

/** A current PIN the mock server answers by ending the session. */
internal const val ENDED_SESSION_CURRENT_PIN = "222222"

/** A tag secret the mock server answers as locked after too many wrong PINs. */
internal const val LOCKED_TAG_SECRET = "locked_tag_secret"

/**
 * Responds 400 Bad Request with [failure] as the body.
 *
 * @param failure Why the PIN is refused.
 * @return The response.
 */
private fun MockRequestHandleScope.pinRefused(failure: PinFailure): HttpResponseData =
    respondMock(status = HttpStatusCode.BadRequest, content = encode(value = failure))

/** A username the mock server answers as a disabled account. */
private const val DISABLED_USERNAME = "disabled_user"

/** A username the mock server answers as rate limited. */
private const val RATE_LIMITED_USERNAME = "rate_limited_user"

/** A username the mock server answers with a server error. */
private const val FAILING_USERNAME = "failing_user"
