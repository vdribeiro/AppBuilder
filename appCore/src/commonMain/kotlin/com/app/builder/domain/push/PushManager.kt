package com.app.builder.domain.push

import kotlin.uuid.Uuid
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import io.ktor.http.HttpStatusCode
import io.ktor.websocket.Frame
import io.ktor.websocket.readText
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.retry
import com.app.builder.core.coroutine.withJitter
import com.app.builder.core.platform.platform
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.device.getDeviceUuid
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.http.getInternetAvailabilityFlow
import com.app.builder.data.http.plugin.GoneException
import com.app.builder.data.http.plugin.UnauthorizedException
import com.app.builder.data.http.plugin.UnsuccessfulStatusException
import com.app.builder.data.http.plugin.UpdateRequiredException
import com.app.builder.data.http.post
import com.app.builder.data.http.webSocket
import com.app.builder.data.serializer.decode
import com.app.builder.domain.devicetoken.DeviceToken

/**
 * Manager implementation for push workflows.
 * Manages the lifecycle of a persistent WebSocket connection to receive user push payloads.
 *
 * @property userUuid The unique identifier of the current user.
 * @property httpClient The HTTP client used for network operations.
 * @property sessionActive Whether the user's session can authenticate with the server. While it can't, no ticket is requested and no token is registered, since the server would refuse them.
 */
class PushManager(
    private val userUuid: Uuid,
    private val httpClient: HttpClient,
    private val sessionActive: Flow<Boolean> = flowOf(value = true),
): PushService {

    /** An isolated scope for the manager's coroutine operations. */
    private val scope = CoroutineScope(context = SupervisorJob())

    /** Guards concurrent start()/stop() transitions. */
    private val mutex = Mutex()

    /** Tracks the currently active Firebase installation ID registration loop. */
    private var tokenJob: Job? = null

    /** Tracks the currently active push loop. */
    private var listenJob: Job? = null

    /** Whether the push socket client feature flag is on. */
    private val socketEnabled: Flow<Boolean> = ClientFlags.flow.map { it.pushSocket }.distinctUntilChanged()

    /** Whether the push Firebase client feature flag is on. */
    private val firebaseEnabled: Flow<Boolean> = ClientFlags.flow.map { it.pushFirebase }.distinctUntilChanged()

    override suspend fun stop() = withContext(context = Dispatcher.IO) {
        mutex.withLock {
            tokenJob?.cancelAndJoin()
            tokenJob = null
            listenJob?.cancelAndJoin()
            listenJob = null
        }
    }

    override fun start() {
        if (!mutex.tryLock()) return
        try {
            startTokenJob()
            startListenJob()
        } finally {
            mutex.unlock()
        }
    }

    /**
     * Observes and registers push token while the device is online, the session is active and the push Firebase feature flag is on.
     * A registration that failed for a reason that can pass, such as a timeout or a server error, is retried with a growing delay until it succeeds or the token or one of those conditions changes.
     * If the job is already running, this is a no-op.
     */
    private fun startTokenJob() {
        if (tokenJob?.isActive != true) tokenJob = scope.launch(context = Dispatcher.Default) {
            Telemetry.info(tag = TAG, message = "Registering token for push notifications")
            combine(
                flow = PushProvider.token.filterNotNull(),
                flow2 = getInternetAvailabilityFlow(),
                flow3 = sessionActive,
                flow4 = firebaseEnabled
            ) { token, online, active, enabled -> token.takeIf { online && active && enabled } }
                .distinctUntilChanged()
                .collectLatest { token ->
                    if (token == null) return@collectLatest

                    retry(
                        retryDelay = ClientConfigs.value.pushRetryDelay,
                        maxRetryDelay = ClientConfigs.value.pushMaxRetryDelay,
                        jitter = ClientConfigs.value.pushRetryJitter,
                        retryIf = { it.isTransient() }
                    ) { registerDeviceToken(token = token) }
                }
        }
    }

    /**
     * Listens for pushes.
     * If the job is already running, this is a no-op.
     */
    private fun startListenJob() {
        if (listenJob?.isActive != true) listenJob = scope.launch(context = Dispatcher.IO) {
            Telemetry.info(tag = TAG, message = "Listen to push notifications")
            combine(
                flow = getInternetAvailabilityFlow(),
                flow2 = sessionActive,
                flow3 = socketEnabled
            ) { online, active, enabled -> online && active && enabled }
                .distinctUntilChanged()
                .collectLatest { connectable ->
                    if (!connectable) return@collectLatest

                    while (this@launch.isActive) {
                        retry(
                            retryDelay = ClientConfigs.value.pushRetryDelay,
                            maxRetryDelay = ClientConfigs.value.pushMaxRetryDelay,
                            jitter = ClientConfigs.value.pushRetryJitter
                        ) { connect() }
                        delay(timeMillis = ClientConfigs.value.pushRetryDelay.withJitter(jitter = ClientConfigs.value.pushRetryJitter))
                    }
                }
        }
    }

    /**
     * Registers this device's Firebase installation ID with the server, so it can be delivered to directly via Firebase Cloud Messaging instead of (or in addition to) the WebSocket push stream.
     *
     * @param token The Firebase installation ID.
     * @throws Throwable The error the registration failed with.
     */
    private suspend fun registerDeviceToken(token: String) = withContext(context = Dispatcher.IO) {
        val registration = DeviceToken(
            deviceUuid = getDeviceUuid(),
            token = token,
            os = platform.os,
        )

        when (val result = httpClient.post<DeviceToken, Unit>(
            request = HttpRequest(url = URL.DeviceTokens),
            body = registration,
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to register device token", throwable = result.error)
                throw result.error
            }

            is HttpResult.Success -> Telemetry.info(tag = TAG, message = "Successfully registered device token")
        }
    }

    /**
     * Whether a request that failed with this error can succeed when repeated: a network failure, a timeout, too many requests or a server error, but not an unauthorized or otherwise refused request.
     *
     * @receiver The error the request failed with.
     * @return `true` if the request can be repeated.
     */
    private fun Throwable.isTransient(): Boolean = when (this) {
        is UnauthorizedException, is GoneException, is UpdateRequiredException -> false
        is UnsuccessfulStatusException -> status.value >= 500 || status == HttpStatusCode.RequestTimeout || status == HttpStatusCode.TooManyRequests
        else -> true
    }

    /**
     * Requests a ticket and listens to the push stream until the connection ends, handing every push payload of this user to [PushProvider].
     *
     * @throws Throwable The error the ticket request or the connection to the push stream failed with.
     */
    private suspend fun connect() {
        listen(ticketUuid = requestTicket()) { userUuid, pushPayload ->
            Telemetry.info(tag = TAG, message = "Received push payload: ${pushPayload.uuid}")
            if (pushPayload.userUuid != userUuid) {
                Telemetry.error(tag = TAG, message = "Push payload is for a different user ${pushPayload.userUuid}")
                return@listen null
            }
            PushProvider.handlePushPayload(pushPayload = pushPayload)
            pushPayload.uuid.toString()
        }
    }

    /**
     * Requests a ticket for a user.
     *
     * @return The ticket UUID.
     * @throws Throwable The error the request failed with.
     */
    private suspend fun requestTicket(): Uuid = withContext(context = Dispatcher.IO) {
        when (val result = httpClient.post<Unit, Uuid>(
            request = HttpRequest(url = URL.Tickets)
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to request a ticket", throwable = result.error)
                throw result.error
            }

            is HttpResult.Success -> {
                Telemetry.info(tag = TAG, message = "Successfully requested a ticket")
                return@withContext result.data
            }
        }
    }

    /**
     * Listens for the push stream.
     *
     * @param ticketUuid The ticket UUID.
     * @param block A callback invoked for every incoming event that returns the acknowledgement payload to the server.
     * @throws Throwable The error the push stream failed to connect with. An error that ends a connected push stream is not thrown.
     */
    private suspend fun listen(ticketUuid: Uuid, block: suspend (Uuid, PushPayload) -> String?) = withContext(context = Dispatcher.IO) {
        var connected = false
        val queryMap: Map<Query, String> = buildMap {
            put(key = Query.TicketUuid, value = ticketUuid.toString())
            put(key = Query.DeviceUuid, value = getDeviceUuid().toString())
        }
        val result = httpClient.webSocket<Frame.Text>(
            request = HttpRequest(
                url = URL.Push,
                queryMap = queryMap,
            ),
            onConnected = {
                Telemetry.info(tag = TAG, message = "Push Stream connected")
                connected = true
            }
        ) { frame ->
            val payload = decode<PushPayload>(value = frame.readText()) ?: return@webSocket
            block(userUuid, payload)?.let { send(frame = Frame.Text(text = it)) }
        }
        if (result is HttpResult.Error && !connected) {
            Telemetry.error(tag = TAG, message = "Unable to connect to the push stream", throwable = result.error)
            throw result.error
        }
    }

    companion object {
        private const val TAG = "PushManager"
    }
}