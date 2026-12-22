package com.app.builder.data.http

/**
 * A type-safe representation of all remote endpoints used within the application, serving as a centralized registry for API routing.
 *
 * @property path The fully qualified URL string for the targeted network request.
 */
sealed class URL(val path: String) {

    companion object {
        /** The local development port. */
        const val DEV_PORT = 8080
        /** The local development base host. */
        const val DEV_HOST = "localhost:$DEV_PORT"
    }

    /** Endpoint for server flags. */
    data object ServerFlags: URL(path = "/api/serverflags")
    /** Endpoint for server configs. */
    data object ServerConfigs: URL(path = "/api/serverconfigs")
    /** Endpoint for client feature flags. */
    data object ClientFlags: URL(path = "/api/clientflags")
    /** Endpoint for client configs. */
    data object ClientConfigs: URL(path = "/api/clientconfigs")
    /** Endpoint for probing server. */
    data object Probe: URL(path = "/api/probe")
    /** Endpoint for registries. */
    data object Registries: URL(path = "/api/registry")
    /** Endpoint for translations. */
    data object Translations: URL(path = "/api/translations")
    /** Endpoint to register a device's Firebase installation ID for push delivery. */
    data object DeviceTokens: URL(path = "/api/device-tokens")
    /** Endpoint for the notification preferences of the current user. */
    data object NotificationPreferences: URL(path = "/api/notification-preferences")
    /** Endpoint to subscribe a device's Firebase installation ID to the broadcast topic. */
    data object BroadcastSubscribe: URL(path = "/api/broadcast/subscribe")
    /** Endpoint for the public SSE broadcast stream, and for publishing a broadcast to every connected client. */
    data object Broadcast: URL(path = "/api/broadcast")
    /** Endpoint to get short-lived one time tickets for authenticated connections. */
    data object Tickets: URL(path = "/api/tickets")
    /** Endpoint for push payloads. */
    data object Push: URL(path = "/api/push")
    /** Endpoint to create an account for a user. */
    data object Register: URL(path = "/api/register")
    /** Endpoint to authenticate an existing user and obtain session tokens. */
    data object Login: URL(path = "/api/login")
    /** Endpoint to authenticate a user with the tag of its account and obtain session tokens. */
    data object TagLogin: URL(path = "/api/login/tag")
    /** Endpoint to create a new tag secret for an account, replacing its previous one. */
    data object CreateTag: URL(path = "/api/create-tag")
    /** Endpoint to remove the tag secret of an account. */
    data object RemoveTag: URL(path = "/api/remove-tag")
    /** Endpoint to set or remove the PIN of the account a session belongs to. */
    data object Pin: URL(path = "/api/pin")
    /** Endpoint to replace the PIN of another user's account with a temporary one. */
    data object ResetPin: URL(path = "/api/reset-pin")
    /** Endpoint to invalidate the current session. */
    data object Logout: URL(path = "/api/logout")
    /** Endpoint to exchange an expired access token for a renewed session token pair. */
    data object RefreshTokens: URL(path = "/api/refresh-tokens")
    /** Endpoint to change the password of the account a session belongs to. */
    data object ChangePassword: URL(path = "/api/change-password")
    /** Endpoint to replace the password of another user's account with a temporary one. */
    data object ResetPassword: URL(path = "/api/reset-password")
    /** Endpoint to replace a temporary password with one chosen by the user, without a session. */
    data object SetPassword: URL(path = "/api/set-password")
    /** Endpoint for accounts. */
    data object Accounts: URL(path = "/api/accounts")
    /** Endpoint for roles. */
    data object Roles: URL(path = "/api/roles")
    /** Endpoint for users. */
    data object Users: URL(path = "/api/users")
    /** Endpoint to report a device location fix. */
    data object DeviceLocations: URL(path = "/api/device-location")
    /** Endpoint for registered codes. */
    data object RegisteredCodes: URL(path = "/api/registered-code")
    /** Endpoint for tasks. */
    data object Tasks: URL(path = "/api/tasks")
    /** Endpoint for time punches. */
    data object TimePunches: URL(path = "/api/time-punches")
    /** Endpoint for files. */
    data object Files: URL(path = "/api/files")
    /** Endpoint for buildings. */
    data object Buildings: URL(path = "/api/buildings")
    /** Endpoint for equipments. */
    data object Equipments: URL(path = "/api/equipments")
    /** Endpoint for building equipments. */
    data object BuildingEquipments: URL(path = "/api/building-equipments")
    /** Endpoint for materials. */
    data object Materials: URL(path = "/api/materials")
    /** Endpoint for building materials. */
    data object BuildingMaterials: URL(path = "/api/building-materials")
    /** Endpoint for building users. */
    data object BuildingUsers: URL(path = "/api/building-users")
    /** Endpoint for equipment users. */
    data object EquipmentUsers: URL(path = "/api/equipment-users")
}