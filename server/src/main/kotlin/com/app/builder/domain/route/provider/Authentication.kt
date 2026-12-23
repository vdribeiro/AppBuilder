package com.app.builder.domain.route.provider

import io.ktor.http.HttpStatusCode
import io.ktor.server.auth.authenticate
import io.ktor.server.routing.Route
import io.ktor.server.routing.post
import com.app.builder.core.security.toUuid
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Header
import com.app.builder.data.http.URL
import com.app.builder.data.serializer.encode
import com.app.builder.domain.EntityType
import com.app.builder.domain.authentication.PasswordChange
import com.app.builder.domain.authentication.PinChange
import com.app.builder.domain.authentication.RegistrationForm
import com.app.builder.domain.authentication.TagLogin
import com.app.builder.domain.authentication.TemporaryPasswordChange
import com.app.builder.domain.authentication.UserCredentials
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionService
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.permission.granted
import com.app.builder.domain.registeredcode.RegisteredCodeCheck
import com.app.builder.domain.registry.Registry
import com.app.builder.domain.route.getHeaderMap
import com.app.builder.domain.route.getOrRespond
import com.app.builder.domain.route.getUserUuid
import com.app.builder.domain.route.receive
import com.app.builder.domain.route.respondFailure
import com.app.builder.domain.route.respondSafely
import com.app.builder.domain.route.saveNotification
import com.app.builder.domain.route.toRegistry
import com.app.builder.domain.route.validateOwnerOrPermission
import com.app.builder.domain.route.validatePermission
import com.app.builder.domain.route.validateRegistryHeaders
import com.app.builder.domain.usecase.authentication.AuthenticationUseCases
import com.app.builder.domain.usecase.authentication.LoginOutcome
import com.app.builder.domain.usecase.authentication.PasswordChangeOutcome
import com.app.builder.domain.usecase.authentication.PasswordResetOutcome
import com.app.builder.domain.usecase.authentication.PinChangeOutcome
import com.app.builder.domain.usecase.authentication.PinResetOutcome
import com.app.builder.domain.usecase.authentication.RegisterOutcome
import com.app.builder.domain.usecase.authentication.TagLoginOutcome
import com.app.builder.domain.usecase.authentication.TemporaryPasswordChangeOutcome
import com.app.builder.domain.usecase.devicetoken.DeviceTokenUseCases
import com.app.builder.domain.usecase.notification.NotificationsUseCases
import com.app.builder.domain.usecase.registry.RegistryUseCases

/**
 * Configures the authentication routing endpoints for the server.
 * This function sets up the HTTP routes required for user identity management.
 * It delegates the core authentication business logic to the provided [AuthenticationUseCases].
 *
 * @param permissionService The permission service.
 * @param authenticationUseCases The collection of use cases handling authentication logic.
 * @param registryUseCases The registry use cases used to record request telemetry.
 * @param notificationsUseCases The use cases saving a notification about every written entity.
 * @param deviceTokenUseCases The use cases removing the Firebase installation ID of a device that logs out.
 */
fun Route.authenticationRoutes(
    permissionService: PermissionService,
    authenticationUseCases: AuthenticationUseCases,
    registryUseCases: RegistryUseCases,
    notificationsUseCases: NotificationsUseCases,
    deviceTokenUseCases: DeviceTokenUseCases
) {
    authenticate {
        post(path = URL.Register.path) {
            if (!call.validateRegistryHeaders()) return@post
            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.ACCOUNT, action = PermissionAction.CREATE)) return@post
            val registrationForm = call.receive<RegistrationForm>() ?: return@post
            if (registrationForm.account.userUuid != registrationForm.user.uuid || registrationForm.account.permissions != registrationForm.account.permissions.granted()) {
                call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid registration form")
                return@post
            }

            when (val outcome = authenticationUseCases.register(registrationForm = registrationForm)) {
                RegisterOutcome.Success -> Unit
                RegisterOutcome.Invalid -> return@post call.respondFailure(status = HttpStatusCode.BadRequest, message = "Invalid registration form")
                is RegisterOutcome.InvalidPassword -> return@post call.respondFailure(status = HttpStatusCode.BadRequest, message = outcome.failure)
                RegisterOutcome.Conflict -> return@post call.respondFailure(status = HttpStatusCode.Conflict, message = "The user already has an account or the username is taken")
                RegisterOutcome.Error -> return@post call.respondFailure(status = HttpStatusCode.InternalServerError, message = "Error registering account")
            }
            val account = registrationForm.account

            call.respondSafely(status = HttpStatusCode.OK, message = account)
            Telemetry.info(tag = TAG, message = "Successful registration for user ${account.userUuid}")

            call.saveNotification(
                notificationsUseCases = notificationsUseCases,
                entityType = EntityType.ACCOUNT,
                entityUuid = account.userUuid,
                ownerUuid = account.userUuid,
                description = "notification_account_created"
            )

            call.toRegistry(
                entityType = EntityType.ACCOUNT,
                entityUuid = account.userUuid,
                payload = encode(value = account),
                change = Registry.Change.CREATED
            )?.let { registryUseCases.upsertRegistry(registry = it) }
        }

        post(path = URL.ResetPassword.path) {
            if (!call.validateRegistryHeaders()) return@post
            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT)) return@post
            val callerUuid = call.getUserUuid() ?: return@post
            val userUuid = call.receive<String>()?.toUuid() ?: run {
                call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid user uuid")
                return@post
            }

            // A user does not reset its own password, which it changes instead
            if (userUuid == callerUuid) {
                call.respondFailure(status = HttpStatusCode.Forbidden, message = "Not authorized to reset the password of the own account")
                return@post
            }

            val temporaryPassword = when (val outcome = authenticationUseCases.resetPassword(userUuid = userUuid)) {
                is PasswordResetOutcome.Success -> outcome.temporaryPassword
                PasswordResetOutcome.NotFound -> return@post call.respondFailure(status = HttpStatusCode.NotFound, message = "Account not found")
                PasswordResetOutcome.NotAllowed -> return@post call.respondFailure(status = HttpStatusCode.Conflict, message = "The account can't log in with a password")
                PasswordResetOutcome.Error -> return@post call.respondFailure(status = HttpStatusCode.InternalServerError, message = "Unable to reset password")
            }

            call.respondSafely(status = HttpStatusCode.OK, message = temporaryPassword)
            Telemetry.info(tag = TAG, message = "Reset the password of user $userUuid")

            call.saveNotification(
                notificationsUseCases = notificationsUseCases,
                entityType = EntityType.ACCOUNT,
                entityUuid = userUuid,
                ownerUuid = userUuid,
                description = "notification_account_password_reset"
            )

            call.toRegistry(
                entityType = EntityType.ACCOUNT,
                entityUuid = userUuid,
                payload = "reset_password"
            )?.let { registryUseCases.upsertRegistry(registry = it) }
        }

        post(path = URL.ResetPin.path) {
            if (!call.validateRegistryHeaders()) return@post
            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT)) return@post
            val callerUuid = call.getUserUuid() ?: return@post
            val userUuid = call.receive<String>()?.toUuid() ?: run {
                call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid user uuid")
                return@post
            }

            // A user doesn't reset its own PIN, which it changes instead
            if (userUuid == callerUuid) {
                call.respondFailure(status = HttpStatusCode.Forbidden, message = "Not authorized to reset the PIN of the own account")
                return@post
            }

            val temporaryPin = when (val outcome = authenticationUseCases.resetPin(userUuid = userUuid)) {
                is PinResetOutcome.Success -> outcome.temporaryPin
                PinResetOutcome.NotFound -> return@post call.respondFailure(status = HttpStatusCode.NotFound, message = "Account not found")
                PinResetOutcome.NoTag -> return@post call.respondFailure(status = HttpStatusCode.Conflict, message = "The account has no tag")
                PinResetOutcome.Error -> return@post call.respondFailure(status = HttpStatusCode.InternalServerError, message = "Unable to reset PIN")
            }

            call.respondSafely(status = HttpStatusCode.OK, message = temporaryPin)
            Telemetry.info(tag = TAG, message = "Reset the PIN of user $userUuid")

            call.saveNotification(
                notificationsUseCases = notificationsUseCases,
                entityType = EntityType.ACCOUNT,
                entityUuid = userUuid,
                ownerUuid = userUuid,
                description = "notification_account_pin_reset"
            )

            call.toRegistry(
                entityType = EntityType.ACCOUNT,
                entityUuid = userUuid,
                payload = "reset_pin"
            )?.let { registryUseCases.upsertRegistry(registry = it) }
        }

        post(path = URL.CreateTag.path) {
            if (!call.validateRegistryHeaders()) return@post
            val userUuid = call.receive<String>()?.toUuid() ?: run {
                call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid user uuid")
                return@post
            }
            // A tag is created with account write permission
            if (!call.validatePermission(permissionService = permissionService, permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT)) return@post

            val secret = call.getOrRespond(
                outcome = authenticationUseCases.createTag(userUuid = userUuid),
                notFound = "Account not found",
                conflict = "The account can't log in with a tag",
                error = "Unable to create tag"
            ) ?: return@post

            call.respondSafely(status = HttpStatusCode.OK, message = secret)
            Telemetry.info(tag = TAG, message = "Created the tag of user $userUuid")

            call.saveNotification(
                notificationsUseCases = notificationsUseCases,
                entityType = EntityType.ACCOUNT,
                entityUuid = userUuid,
                ownerUuid = userUuid,
                description = "notification_account_tag_created"
            )

            call.toRegistry(
                entityType = EntityType.ACCOUNT,
                entityUuid = userUuid,
                payload = "create_tag"
            )?.let { registryUseCases.upsertRegistry(registry = it) }
        }

        post(path = URL.RemoveTag.path) {
            if (!call.validateRegistryHeaders()) return@post
            val userUuid = call.receive<String>()?.toUuid() ?: run {
                call.respondSafely(status = HttpStatusCode.BadRequest, message = "Invalid user uuid")
                return@post
            }
            // A user can remove its own tag, while the tag of any other user takes account write permission
            if (!call.validateOwnerOrPermission(permissionService = permissionService, ownerUuid = userUuid, permissionType = PermissionType.ACCOUNT, action = PermissionAction.EDIT)) return@post

            call.getOrRespond(
                outcome = authenticationUseCases.deleteTag(userUuid = userUuid),
                notFound = "Account not found",
                error = "Unable to remove tag"
            ) ?: return@post

            call.respondSafely(status = HttpStatusCode.OK, message = userUuid)
            Telemetry.info(tag = TAG, message = "Removed the tag of user $userUuid")

            call.saveNotification(
                notificationsUseCases = notificationsUseCases,
                entityType = EntityType.ACCOUNT,
                entityUuid = userUuid,
                ownerUuid = userUuid,
                description = "notification_account_tag_removed"
            )

            call.toRegistry(
                entityType = EntityType.ACCOUNT,
                entityUuid = userUuid,
                payload = "remove_tag"
            )?.let { registryUseCases.upsertRegistry(registry = it) }
        }
    }

    post(path = URL.SetPassword.path) {
        if (!call.validateRegistryHeaders()) return@post
        val temporaryPasswordChange = call.receive<TemporaryPasswordChange>() ?: return@post

        val userUuid = when (val outcome = authenticationUseCases.changeTemporaryPassword(temporaryPasswordChange = temporaryPasswordChange)) {
            is TemporaryPasswordChangeOutcome.Success -> outcome.userUuid
            TemporaryPasswordChangeOutcome.Rejected -> return@post call.respondFailure(status = HttpStatusCode.Unauthorized, message = "Invalid credentials")
            TemporaryPasswordChangeOutcome.Disabled -> return@post call.respondFailure(status = HttpStatusCode.Forbidden, message = "Account disabled")
            TemporaryPasswordChangeOutcome.Locked -> return@post call.respondFailure(status = HttpStatusCode.TooManyRequests, message = "Too many failed logins")
            is TemporaryPasswordChangeOutcome.InvalidPassword -> return@post call.respondFailure(status = HttpStatusCode.BadRequest, message = outcome.failure)
            TemporaryPasswordChangeOutcome.Error -> return@post call.respondFailure(status = HttpStatusCode.InternalServerError, message = "Unable to set password")
        }

        call.respondSafely(status = HttpStatusCode.OK, message = userUuid)
        Telemetry.info(tag = TAG, message = "Successfully replaced the temporary password of user $userUuid")

        call.toRegistry(
            entityType = EntityType.ACCOUNT,
            entityUuid = userUuid,
            userUuid = userUuid,
            payload = "set_password"
        )?.let { registryUseCases.upsertRegistry(registry = it) }
    }

    post(path = URL.Login.path) {
        if (!call.validateRegistryHeaders()) return@post
        val credentials = call.receive<UserCredentials>() ?: return@post

        val result = when (val outcome = authenticationUseCases.login(credentials = credentials)) {
            is LoginOutcome.Success -> outcome.authentication
            LoginOutcome.Rejected -> return@post call.respondFailure(status = HttpStatusCode.Unauthorized, message = "Invalid credentials")
            LoginOutcome.Disabled -> return@post call.respondFailure(status = HttpStatusCode.Forbidden, message = "Account disabled")
            LoginOutcome.PasswordChangeRequired -> return@post call.respondFailure(status = HttpStatusCode.Conflict, message = "The temporary password has to be replaced")
            LoginOutcome.NotAllowed -> return@post call.respondFailure(status = HttpStatusCode.MethodNotAllowed, message = "The account can't log in with a password")
            LoginOutcome.Locked -> return@post call.respondFailure(status = HttpStatusCode.TooManyRequests, message = "Too many failed logins")
            LoginOutcome.Error -> return@post call.respondFailure(status = HttpStatusCode.InternalServerError, message = "Unable to login")
        }

        call.respondSafely(status = HttpStatusCode.OK, message = result)
        Telemetry.info(tag = TAG, message = "Successful login for user ${result.user.uuid}")

        call.toRegistry(
            entityType = EntityType.ACCOUNT,
            entityUuid = result.user.uuid,
            userUuid = result.user.uuid,
            payload = "login"
        )?.let { registryUseCases.upsertRegistry(registry = it) }
    }

    post(path = URL.TagLogin.path) {
        if (!call.validateRegistryHeaders()) return@post
        val tagLogin = call.receive<TagLogin>() ?: return@post

        val outcome = authenticationUseCases.loginWithTag(tagLogin = tagLogin)
        val result = when (outcome) {
            is TagLoginOutcome.Success -> outcome.authentication
            TagLoginOutcome.Rejected -> return@post call.respondFailure(status = HttpStatusCode.Unauthorized, message = "Invalid tag")
            TagLoginOutcome.Disabled -> return@post call.respondFailure(status = HttpStatusCode.Forbidden, message = "Account disabled")
            TagLoginOutcome.PasswordChangeRequired -> return@post call.respondFailure(status = HttpStatusCode.Conflict, message = "The temporary password has to be replaced")
            is TagLoginOutcome.InvalidPin -> return@post call.respondFailure(status = HttpStatusCode.BadRequest, message = outcome.failure)
            TagLoginOutcome.Locked -> return@post call.respondFailure(status = HttpStatusCode.TooManyRequests, message = "Too many wrong PINs")
            TagLoginOutcome.Error -> return@post call.respondFailure(status = HttpStatusCode.InternalServerError, message = "Unable to login")
        }

        call.respondSafely(status = HttpStatusCode.OK, message = result)
        Telemetry.info(tag = TAG, message = "Successful tag login for user ${result.user.uuid}")

        call.toRegistry(
            entityType = EntityType.ACCOUNT,
            entityUuid = result.user.uuid,
            userUuid = result.user.uuid,
            payload = when (outcome.check) {
                RegisteredCodeCheck.OUT_OF_PLACE -> "tag_login_out_of_place"
                RegisteredCodeCheck.LOCATION_UNKNOWN -> "tag_login_location_unknown"
                else -> "tag_login"
            }
        )?.let { registryUseCases.upsertRegistry(registry = it) }
    }

    post(path = URL.Pin.path) {
        if (!call.validateRegistryHeaders()) return@post
        val pinChange = call.receive<PinChange>() ?: return@post

        val userUuid = when (val outcome = authenticationUseCases.changePin(pinChange = pinChange)) {
            is PinChangeOutcome.Success -> outcome.userUuid
            PinChangeOutcome.Rejected -> return@post call.respondFailure(status = HttpStatusCode.Unauthorized, message = "Invalid or expired refresh token")
            PinChangeOutcome.Locked -> return@post call.respondFailure(status = HttpStatusCode.TooManyRequests, message = "Too many wrong PINs")
            is PinChangeOutcome.InvalidPin -> return@post call.respondFailure(status = HttpStatusCode.BadRequest, message = outcome.failure)
            PinChangeOutcome.Error -> return@post call.respondFailure(status = HttpStatusCode.InternalServerError, message = "Unable to change PIN")
        }

        call.respondSafely(status = HttpStatusCode.OK, message = userUuid)
        Telemetry.info(tag = TAG, message = "Successfully changed the PIN of user $userUuid")

        call.toRegistry(
            entityType = EntityType.ACCOUNT,
            entityUuid = userUuid,
            userUuid = userUuid,
            payload = if (pinChange.pin == null) "remove_pin" else "set_pin"
        )?.let { registryUseCases.upsertRegistry(registry = it) }
    }

    post(path = URL.Logout.path) {
        if (!call.validateRegistryHeaders()) return@post
        val refreshToken = call.receive<String>() ?: return@post

        val userUuid = call.getOrRespond(
            outcome = authenticationUseCases.logout(refreshToken = refreshToken),
            rejected = "Invalid or expired refresh token",
            error = "Unable to logout"
        ) ?: return@post

        call.getHeaderMap()[Header.DeviceUuid.header]?.toUuid()?.let { deviceUuid ->
            deviceTokenUseCases.removeDeviceToken(userUuid = userUuid, deviceUuid = deviceUuid)
        }

        call.respondSafely(status = HttpStatusCode.OK, message = userUuid)
        Telemetry.info(tag = TAG, message = "Successfully logged out")

        call.toRegistry(
            entityType = EntityType.ACCOUNT,
            entityUuid = userUuid,
            userUuid = userUuid,
            payload = "logout"
        )?.let { registryUseCases.upsertRegistry(registry = it) }
    }

    post(path = URL.RefreshTokens.path) {
        val refreshToken = call.receive<String>() ?: return@post

        val bearerToken = call.getOrRespond(
            outcome = authenticationUseCases.refreshTokens(refreshToken = refreshToken),
            rejected = "Invalid or expired refresh token",
            error = "Unable to refresh tokens"
        ) ?: return@post

        call.respondSafely(status = HttpStatusCode.OK, message = bearerToken)
        Telemetry.info(tag = TAG, message = "Successfully refreshed tokens")
    }

    post(path = URL.ChangePassword.path) {
        if (!call.validateRegistryHeaders()) return@post
        val passwordChange = call.receive<PasswordChange>() ?: return@post

        val userUuid = when (val outcome = authenticationUseCases.changePassword(passwordChange = passwordChange)) {
            is PasswordChangeOutcome.Success -> outcome.userUuid
            PasswordChangeOutcome.Rejected -> return@post call.respondFailure(status = HttpStatusCode.Unauthorized, message = "Invalid or expired refresh token")
            is PasswordChangeOutcome.InvalidPassword -> return@post call.respondFailure(status = HttpStatusCode.BadRequest, message = outcome.failure)
            PasswordChangeOutcome.Error -> return@post call.respondFailure(status = HttpStatusCode.InternalServerError, message = "Unable to change password")
        }

        call.respondSafely(status = HttpStatusCode.OK, message = userUuid)
        Telemetry.info(tag = TAG, message = "Successfully changed the password of user $userUuid")

        call.toRegistry(
            entityType = EntityType.ACCOUNT,
            entityUuid = userUuid,
            userUuid = userUuid,
            payload = "change_password"
        )?.let { registryUseCases.upsertRegistry(registry = it) }
    }
}

private const val TAG = "AuthenticationRoute"