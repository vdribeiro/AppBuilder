package com.app.builder.core.config

import kotlinx.serialization.Serializable
import com.app.builder.core.coroutine.StateHolder

/** Centralized config container to change system capabilities dynamically. */
@Serializable
data class ClientConfigs(
    /** Minimum window width in dp from which a list and its detail are shown side by side. */
    val splitScreenMinimumWidth: Int,
    /** Default fraction of split-screen width given to the end pane versus the start pane from 1 to 99 percent. */
    val splitPaneRatio: Int,
    /** Time in milliseconds an inline edit must stay unchanged before it is saved. */
    val inputDebounceMillis: Long,
    /** Maximum time in milliseconds allowed to establish a connection with the server. */
    val httpConnectTimeoutMillis: Long,
    /** Maximum time in milliseconds of inactivity allowed between incoming data packets. */
    val httpSocketTimeoutMillis: Long,
    /** Maximum total time in milliseconds allowed to process an HTTP call from request to response. */
    val httpRequestTimeoutMillis: Long,
    /** Maximum total time in milliseconds allowed to upload or download the content of a file, which replaces [httpRequestTimeoutMillis] for those requests. */
    val httpContentTimeoutMillis: Long,
    /** Maximum milliseconds the device clock may drift from the server clock before it is flagged as untrustworthy. Keep in range of the server's [ServerConfigs.timestampFutureTolerance]. If the client trusts a drift the server won't tolerate, its requests start failing timestamp validation. */
    val clockDriftTolerance: Long,
    /** Delay in milliseconds between clock recalibration probes while the client's clock is untrusted. The first probe fires immediately on distrust. The loop stops once trust is regained. */
    val clockProbeInterval: Long,
    /** Maximum number of attempts before a job is marked permanently as failed instead of retried. */
    val schedulerMaxAttempts: Int,
    /** Initial delay in milliseconds before a retried job becomes eligible to run again, doubling on each subsequent attempt up to [schedulerMaxRetryDelay]. */
    val schedulerRetryDelay: Long,
    /** Ceiling in milliseconds for the job retry backoff described in [schedulerRetryDelay]. */
    val schedulerMaxRetryDelay: Long,
    /** Largest fraction, from 0 to 1, by which each scheduler retry wait is randomly lengthened or shortened, never past [schedulerMaxRetryDelay]. */
    val schedulerRetryJitter: Double,
    /** Time in milliseconds a job may stay pending or running, counted from when it was queued, before the client is reported as not synced. */
    val schedulerSyncTolerance: Long,
    /** Time in milliseconds a delta sync reaches back from the latest server receipt time it saw, so rows the server stored just before that time are fetched again. */
    val syncOverlapMillis: Long,
    /** The maximum number of push payloads to remember. */
    val maxHandledPayloads: Int,
    /** Initial delay in milliseconds before the first broadcast reconnect attempt, and the value the backoff resets to after a successful reconnect. Doubles on each subsequent failure up to [broadcastMaxRetryDelay]. */
    val broadcastRetryDelay: Long,
    /** Ceiling in milliseconds for the broadcast reconnect backoff described in [broadcastRetryDelay]. */
    val broadcastMaxRetryDelay: Long,
    /** Interval in milliseconds at which the client's WebSocket client sends keep-alive PING frames. Applies to the push connection and any other WebSocket opened through the shared HTTP client. */
    val pushPingInterval: Long,
    /** Initial delay in milliseconds before the first push WebSocket reconnect attempt, reset on a successful reconnect and doubling on each failure up to [pushMaxRetryDelay]. */
    val pushRetryDelay: Long,
    /** Ceiling in milliseconds for the push reconnect backoff described in [pushRetryDelay]. */
    val pushMaxRetryDelay: Long,
    /** Largest fraction, from 0 to 1, by which each push reconnect and push token registration retry wait is randomly lengthened or shortened. */
    val pushRetryJitter: Double,
    /** Maximum number of parameters chunked into a single lookup. Must stay under SQLite's bound-parameter limit per statement. */
    val batchSize: Int,
    /** Minimum displacement in meters the device must move before a new location fix is delivered. */
    val locationDisplacementMeters: Float,
    /** Fastest rate in milliseconds at which location fixes may be delivered. Updates are never more frequent than this value. */
    val locationIntervalMillis: Long,
    /** Maximum time in milliseconds to wait for the cached last known location before giving up and answering from the last fix the update loop captured. */
    val locationQueryTimeoutMillis: Long,
    /** Longest shift, in hours, the working hours report allows by default before it warns that a time punch may be missing. */
    val workingHoursMaxShiftHours: Int,
) {
    /** Holds the client configs. */
    companion object: StateHolder<ClientConfigs>(
        initialValue = ClientConfigs(
            splitScreenMinimumWidth = 600,
            splitPaneRatio = 60,
            inputDebounceMillis = 2_000L,
            httpConnectTimeoutMillis = 20_000L,
            httpSocketTimeoutMillis = 50_000L,
            httpRequestTimeoutMillis = 120_000L,
            httpContentTimeoutMillis = 3_600_000L,
            clockDriftTolerance = 60_000L,
            clockProbeInterval = 30_000L,
            schedulerMaxAttempts = 5,
            schedulerRetryDelay = 5_000L,
            schedulerMaxRetryDelay = 30_000L,
            schedulerRetryJitter = 0.2,
            schedulerSyncTolerance = 15_000L,
            syncOverlapMillis = 60_000L,
            maxHandledPayloads = 500,
            broadcastRetryDelay = 2_000L,
            broadcastMaxRetryDelay = 30_000L,
            pushPingInterval = 30_000L,
            pushRetryDelay = 2_000L,
            pushMaxRetryDelay = 30_000L,
            pushRetryJitter = 0.2,
            batchSize = 900,
            locationDisplacementMeters = 10f,
            locationIntervalMillis = 60_000L,
            locationQueryTimeoutMillis = 2_000L,
            workingHoursMaxShiftHours = 8,
        )
    )
}
