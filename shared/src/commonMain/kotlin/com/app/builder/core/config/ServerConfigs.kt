package com.app.builder.core.config

import kotlinx.serialization.Serializable
import com.app.builder.core.coroutine.StateHolder

/** Centralized config container to change system capabilities dynamically. */
@Serializable
data class ServerConfigs(
    /** Maximum number of milliseconds a client timestamp may be ahead of server arrival time before the request is rejected. Widening this reduces tamper-resistance. Interacts with the client's [ClientConfigs.clockDriftTolerance]. */
    val timestampFutureTolerance: Long,
    /** Access token validity in milliseconds. Independent of [refreshTokenValidity]. A shorter value just forces more frequent silent refreshes. */
    val accessTokenValidity: Long,
    /** Refresh token validity in milliseconds. Should be meaningfully larger than [accessTokenValidity], since it's the true session lifetime the access token is refreshed within. */
    val refreshTokenValidity: Long,
    /** Time in milliseconds a refresh token stays accepted after it was rotated, so a client that never received the rotated pair, such as when the response was lost, can still recover its session. */
    val refreshTokenGracePeriod: Long,
    /** Time in milliseconds a disabled account may keep refreshing the session it already had, counted from when the account was disabled. Refreshing never moves the session expiry past it. */
    val deletedAccountSessionValidity: Long,
    /** Number of wrong current passwords a session may give when changing the password. The session is ended on the last one, so the user has to log in again. Values below 1 count as 1. */
    val maxPasswordAttempts: Int,
    /** Minimum number of characters of a password set when registering an account or changing its password. Passwords set before a raise stay valid. */
    val minPasswordLength: Int,
    /** Time in milliseconds a temporary password set by a password reset stays valid. Once it expires, the account cannot log in until its password is reset again. */
    val temporaryPasswordValidity: Long,
    /** Number of failed logins a username may have within [loginLockDuration] of each other before every login with it is refused for [loginLockDuration]. Values below 1 count as 1. */
    val maxLoginAttempts: Int,
    /** Time in milliseconds a username stays locked after reaching [maxLoginAttempts], and within which failed logins are counted together. */
    val loginLockDuration: Long,
    /** Number of wrong PINs an account may give when logging in with its tag before every login with its tag is refused, until it logs in with its password. Values below 1 count as 1. */
    val maxPinAttempts: Int,
    /** Global per-IP rate limiter maximum requests per period, applied to every route not covered by a specific limiter. */
    val rateLimiterLimit: Int,
    /** Global rate limiter refill period in milliseconds. */
    val rateLimiterRefillPeriod: Long,
    /** Per-IP rate limiter maximum requests per period applied to the health check route. */
    val rateLimiterProbeLimit: Int,
    /** Probe rate limiter refill period in milliseconds. */
    val rateLimiterProbeRefillPeriod: Long,
    /** Per-IP rate limiter maximum requests per period applied to the broadcast routes. */
    val rateLimiterBroadcastLimit: Int,
    /** Broadcast rate limiter refill period in milliseconds. */
    val rateLimiterBroadcastRefillPeriod: Long,
    /** Interval in milliseconds at which the server sends SSE heartbeat pings on the broadcast route, to keep the connection alive and detect dead ones. */
    val broadcastPingInterval: Long,
    /** Maximum number of concurrent SSE broadcast connections accepted by this server instance. Enforced per-instance in memory, not cluster-wide. */
    val broadcastMaxConnections: Int,
    /** Maximum number of attempts to deliver a broadcast payload to a session before giving up and dropping the connection. */
    val broadcastMaxAttempts: Int,
    /** Initial delay in milliseconds before retrying a failed broadcast payload delivery. Doubles on each subsequent attempt up to [broadcastMaxAttempts], with no maximum-delay cap. */
    val broadcastRetryDelay: Long,
    /** Interval in milliseconds at which the server sends WebSocket PING frames to push clients. Paired with [pushTimeout] as the liveness check for push connections. */
    val pushPingInterval: Long,
    /** Time in milliseconds the server waits for a push WebSocket to respond before considering it dead. Should leave room for at least one ping/pong round trip relative to [pushPingInterval]. */
    val pushTimeout: Long,
    /** Maximum number of concurrent push WebSocket connections across the whole cluster, based on live rows in the presence table rather than just this instance. */
    val pushMaxConnections: Int,
    /** Maximum number of concurrent push WebSocket connections allowed for a single user, enforced within the global [pushMaxConnections] cap. It is effectively the binding limit for a single user's multi-device fan-out. */
    val pushMaxUserConnections: Int,
    /** Maximum number of attempts to deliver a push payload to a device before giving up and dropping the connection. */
    val pushMaxAttempts: Int,
    /** Initial delay in milliseconds before retrying a failed push payload delivery. It doubles on each subsequent attempt up to [pushMaxAttempts], with no maximum-delay cap. */
    val pushRetryDelay: Long,
    /** Time in milliseconds a one-time connection ticket remains valid after issuance. An expired ticket is deleted and rejected on use, so the client must request a fresh one before opening the push WebSocket. */
    val ticketTtl: Long,
    /** Interval in milliseconds at which this server instance refreshes the heartbeat of its live connection presence rows. Must stay below [presenceTtl], or a delayed heartbeat can cause a still-connected device to be wrongly pruned as dead. */
    val presenceHeartbeatInterval: Long,
    /** Age in milliseconds beyond which a connection presence row without a heartbeat is considered dead and eligible for pruning. Should be meaningfully larger than [presenceHeartbeatInterval] (see there). */
    val presenceTtl: Long,
    /** Default number of entries returned per page when the client omits the page size. Clamped through the same [maxPageSize] bound as any client-supplied value. */
    val pageSize: Int,
    /** Upper bound on entries returned per page. */
    val maxPageSize: Int,
    /** Largest request body accepted, in bytes. A bigger body is refused with 413 Payload Too Large. */
    val maxBodySize: Long,
    /** Largest content accepted in a file upload, in bytes, which [maxBodySize] does not count. A bigger file is refused with 413 Payload Too Large. */
    val maxFileSize: Long,
    /** Time in milliseconds a deleted row is kept after the server stored its deletion. Older deleted rows are purged and can't be restored, and a delta sync whose watermark is older is refused with 410 Gone. */
    val tombstoneRetention: Long,
    /** Interval in milliseconds at which each server instance purges the deleted rows older than [tombstoneRetention]. */
    val tombstonePurgeInterval: Long,
    /** Distance in meters a registered code that stays in a place may be read from that place. A code read farther away, or from an unknown place, fails the check of its instruction. */
    val registeredCodeRadius: Int,
    /** Number of the oldest app version the server answers. A request from an older one is refused with 426 Upgrade Required, and the app asks the user to update it. */
    val minClientVersion: Long,
    /** Address the Android app is updated from, or empty for none. */
    val updateLinkAndroid: String,
    /** Address the iOS app is updated from, or empty for none. */
    val updateLinkIos: String,
    /** Address the macOS app is updated from, or empty for none. */
    val updateLinkMac: String,
    /** Address the Windows app is updated from, or empty for none. */
    val updateLinkWindows: String,
    /** Address the Linux app is updated from, or empty for none. */
    val updateLinkLinux: String,
) {
    /** Holds the server configs. */
    companion object: StateHolder<ServerConfigs>(
        initialValue = ServerConfigs(
            timestampFutureTolerance = 60_000L,
            accessTokenValidity = 3_600_000L,
            refreshTokenValidity = 2_592_000_000L,
            refreshTokenGracePeriod = 60_000L,
            deletedAccountSessionValidity = 2_592_000_000L,
            maxPasswordAttempts = 3,
            minPasswordLength = 10,
            temporaryPasswordValidity = 86_400_000L,
            maxLoginAttempts = 5,
            loginLockDuration = 300_000L,
            maxPinAttempts = 3,
            rateLimiterLimit = 200,
            rateLimiterRefillPeriod = 60_000L,
            rateLimiterProbeLimit = 5,
            rateLimiterProbeRefillPeriod = 30_000L,
            rateLimiterBroadcastLimit = 10,
            rateLimiterBroadcastRefillPeriod = 60_000L,
            broadcastPingInterval = 15_000L,
            broadcastMaxConnections = 10_000,
            broadcastMaxAttempts = 3,
            broadcastRetryDelay = 2_000L,
            pushPingInterval = 15_000L,
            pushTimeout = 15_000L,
            pushMaxConnections = 10_000,
            pushMaxUserConnections = 10,
            pushMaxAttempts = 3,
            pushRetryDelay = 2_000L,
            ticketTtl = 30_000L,
            presenceHeartbeatInterval = 15_000L,
            presenceTtl = 45_000L,
            pageSize = 200,
            maxPageSize = 1_000,
            maxBodySize = 1_048_576L,
            maxFileSize = 209_715_200L,
            tombstoneRetention = 7_776_000_000L,
            tombstonePurgeInterval = 86_400_000L,
            registeredCodeRadius = 100,
            minClientVersion = 0,
            updateLinkAndroid = "",
            updateLinkIos = "",
            updateLinkMac = "",
            updateLinkWindows = "",
            updateLinkLinux = "",
        )
    )
}
