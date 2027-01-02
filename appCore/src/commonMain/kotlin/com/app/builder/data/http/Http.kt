package com.app.builder.data.http

import kotlin.coroutines.cancellation.CancellationException
import kotlin.uuid.Uuid
import kotlinx.coroutines.flow.consumeAsFlow
import kotlinx.coroutines.flow.filterIsInstance
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.sse.ClientSSESession
import io.ktor.client.plugins.sse.serverSentEvents
import io.ktor.client.plugins.timeout
import io.ktor.client.plugins.websocket.DefaultClientWebSocketSession
import io.ktor.client.plugins.websocket.webSocket
import io.ktor.client.request.get
import io.ktor.client.request.head
import io.ktor.client.request.header
import io.ktor.client.request.post
import io.ktor.client.request.prepareGet
import io.ktor.client.request.setBody
import io.ktor.client.statement.bodyAsChannel
import io.ktor.http.ContentType
import io.ktor.http.URLProtocol
import io.ktor.http.contentType
import io.ktor.http.encodeURLPath
import io.ktor.http.encodeURLQueryComponent
import io.ktor.sse.ServerSentEvent
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.ByteWriteChannel
import io.ktor.websocket.Frame
import com.app.builder.ServerConfig
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.platform.developmentMode
import com.app.builder.data.http.URL.Companion.DEV_HOST
import com.app.builder.data.serializer.encode

/**
 * Executes a type-safe HTTP HEAD request.
 *
 * @param request The request data.
 * @return A [HttpResult.Success] on success, or a [HttpResult.Error] encapsulating the caught exception.
 * @throws CancellationException If the calling coroutine is canceled.
 */
suspend fun HttpClient.head(
    request: HttpRequest
): HttpResult<Unit> = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        head(urlString = "$baseUrl${request.url.path.encodeURLPath()}") {
            request.headerMap.forEach { header(key = it.key.header, value = it.value) }
            request.queryMap.forEach { url.parameters.append(name = it.key.parameter, value = it.value) }
        }
        HttpResult.Success(data = Unit)
    }.getOrElse { HttpResult.Error(error = it) }
}

/**
 * Executes a type-safe HTTP GET request.
 *
 * @param T The expected response model type.
 * @param request The request data.
 * @return A [HttpResult.Success] containing [T] on success, or a [HttpResult.Error] encapsulating the caught exception.
 * @throws CancellationException If the calling coroutine is canceled.
 */
suspend inline fun <reified T> HttpClient.get(
    request: HttpRequest
): HttpResult<T> = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        val response = get(urlString = "$baseUrl${request.url.path.encodeURLPath()}") {
            request.headerMap.forEach { header(key = it.key.header, value = it.value) }
            request.queryMap.forEach { url.parameters.append(name = it.key.parameter, value = it.value) }
        }
        HttpResult.Success(data = response.body<T>())
    }.getOrElse { HttpResult.Error(error = it) }
}

/**
 * Executes a type-safe HTTP GET request for a single entity, addressed by [uuid] as a trailing path segment.
 *
 * @param T The expected response model type.
 * @param request The request data.
 * @param uuid The unique identifier of the entity to fetch, appended to [request]'s path.
 * @return A [HttpResult.Success] containing [T] on success, or a [HttpResult.Error] encapsulating the caught exception.
 * @throws CancellationException If the calling coroutine is canceled.
 */
suspend inline fun <reified T> HttpClient.get(
    request: HttpRequest,
    uuid: Uuid
): HttpResult<T> = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        val response = get(urlString = "$baseUrl${request.url.path.encodeURLPath()}/$uuid") {
            request.headerMap.forEach { header(key = it.key.header, value = it.value) }
            request.queryMap.forEach { url.parameters.append(name = it.key.parameter, value = it.value) }
        }
        HttpResult.Success(data = response.body<T>())
    }.getOrElse { HttpResult.Error(error = it) }
}

/**
 * Executes a series of type-safe HTTP GET requests, following a descending keyset cursor one page at a time (newest items first) until a page returns fewer items than [pageSize], meaning no data remains.
 *
 * @param T The expected item type per page.
 * @param request The base request.
 * @param pageSize The number of items requested per page.
 * @param cursorOf Extracts the [Query.CursorUtc] and [Query.CursorUuid] pair from an item, used to continue to the next page.
 * @param onPage Invoked with each page's items, in order. Return [HttpResult.Error] to abort pagination early.
 * @return [HttpResult.Success] once every page has been consumed, or the first [HttpResult.Error] encountered from the network or from [onPage].
 * @throws CancellationException If the calling coroutine is canceled.
 */
suspend inline fun <reified T> HttpClient.getPaginated(
    request: HttpRequest,
    pageSize: Int,
    crossinline cursorOf: (T) -> Pair<String, String>,
    crossinline onPage: suspend (List<T>) -> HttpResult<Unit>
): HttpResult<Unit> = withContext(context = Dispatcher.IO) {
    var cursorUtc: String? = null
    var cursorUuid: String? = null

    do {
        val queryMap = buildMap {
            putAll(from = request.queryMap)
            cursorUtc?.let { put(key = Query.CursorUtc, value = it) }
            cursorUuid?.let { put(key = Query.CursorUuid, value = it) }
            put(key = Query.PageSize, value = pageSize.toString())
        }
        val items = when (val result = get<List<T>>(request = request.copy(queryMap = queryMap))) {
            is HttpResult.Error -> return@withContext HttpResult.Error(error = result.error)
            is HttpResult.Success -> result.data
        }
        when (val result = onPage(items)) {
            is HttpResult.Error -> return@withContext result
            is HttpResult.Success -> Unit
        }
        items.lastOrNull()?.let { last ->
            val [utc, uuid] = cursorOf(last)
            cursorUtc = utc
            cursorUuid = uuid
        }
    } while (items.size == pageSize)

    HttpResult.Success(data = Unit)
}

/**
 * Executes a type-safe HTTP POST request.
 *
 * @param B The type of the serialized request body payload.
 * @param T The expected response model type.
 * @param request The request data.
 * @param body The optional content payload sent in the HTTP request body.
 * @return A [HttpResult.Success] containing [T] on success, or a [HttpResult.Error] encapsulating the caught exception.
 * @throws CancellationException If the calling coroutine is canceled.
 */
suspend inline fun <reified B, reified T> HttpClient.post(
    request: HttpRequest,
    body: B? = null,
): HttpResult<T> = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        val response = post(urlString = "$baseUrl${request.url.path.encodeURLPath()}") {
            request.headerMap.forEach { header(key = it.key.header, value = it.value) }
            request.queryMap.forEach { url.parameters.append(name = it.key.parameter, value = it.value) }
            contentType(type = ContentType.Application.Json)
            setBody(body = body)
        }
        HttpResult.Success(data = response.body<T>())
    }.getOrElse { HttpResult.Error(error = it) }
}

/**
 * Downloads the content of an entity, addressed by [uuid], without holding it in memory. The request may take up to [ClientConfigs.httpContentTimeoutMillis] in total.
 *
 * @param T The type of the value returned by [onContent].
 * @param request The request data.
 * @param uuid The unique identifier of the entity, appended to [request]'s path.
 * @param onContent Reads the content, which is only available while it runs.
 * @return A [HttpResult.Success] containing the value of [onContent] on success, or a [HttpResult.Error] encapsulating the caught exception.
 * @throws CancellationException If the calling coroutine is canceled.
 */
suspend fun <T> HttpClient.getContent(
    request: HttpRequest,
    uuid: Uuid,
    onContent: suspend (ByteReadChannel) -> T
): HttpResult<T> = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        val data = prepareGet(urlString = "$baseUrl${request.url.path.encodeURLPath()}/$uuid/content") {
            request.headerMap.forEach { header(key = it.key.header, value = it.value) }
            timeout { requestTimeoutMillis = ClientConfigs.value.httpContentTimeoutMillis }
        }.execute { onContent(it.bodyAsChannel()) }
        HttpResult.Success(data = data)
    }.getOrElse { HttpResult.Error(error = it) }
}

/**
 * Executes a type-safe HTTP POST request carrying a body and a content in one `multipart/form-data` request, without holding the content in memory.
 * The JSON of the body comes first, so the server can check it before reading the content. The request may take up to [ClientConfigs.httpContentTimeoutMillis] in total.
 *
 * @param B The type of the serialized body.
 * @param T The expected response model type.
 * @param request The request data.
 * @param body The body, sent as JSON.
 * @param size The size of the content, in bytes.
 * @param onSend Writes the content to the channel. It runs again when the request is sent again.
 * @return A [HttpResult.Success] containing [T] on success, or a [HttpResult.Error] encapsulating the caught exception.
 * @throws CancellationException If the calling coroutine is canceled.
 */
suspend inline fun <reified B, reified T> HttpClient.postContent(
    request: HttpRequest,
    body: B,
    size: Long,
    noinline onSend: suspend (ByteWriteChannel) -> Unit
): HttpResult<T> = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        val json = encode(value = body) ?: error(message = "Unable to encode the body")
        val response = post(urlString = "$baseUrl${request.url.path.encodeURLPath()}") {
            request.headerMap.forEach { header(key = it.key.header, value = it.value) }
            request.queryMap.forEach { url.parameters.append(name = it.key.parameter, value = it.value) }
            timeout { requestTimeoutMillis = ClientConfigs.value.httpContentTimeoutMillis }
            setBody(body = MultipartContent(json = json, size = size, onSend = onSend))
        }
        HttpResult.Success(data = response.body<T>())
    }.getOrElse { HttpResult.Error(error = it) }
}

/**
 * Establishes an SSE connection to the specified endpoint and listens for incoming events.
 * This function suspends until the connection is closed.
 *
 * @param request The request data.
 * @param onConnected A callback function invoked after a successful connection.
 * @param block A callback function invoked for every incoming event.
 * @return A [HttpResult.Success] on success, or a [HttpResult.Error] encapsulating the caught exception.
 * @throws CancellationException If the calling coroutine is canceled.
 */
suspend fun HttpClient.sse(
    request: HttpRequest,
    onConnected: suspend ClientSSESession.() -> Unit,
    block: suspend ClientSSESession.(ServerSentEvent) -> Unit,
): HttpResult<Unit> = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        serverSentEvents(urlString = "$baseUrl${request.url.path.encodeURLPath()}") {
            onConnected()
            incoming.collect { event -> block(event) }
        }
        HttpResult.Success(data = Unit)
    }.getOrElse { HttpResult.Error(error = it) }
}

/**
 * Establishes a WebSocket connection to the specified endpoint and listens for incoming frames.
 * This function suspends until the connection is closed.
 *
 * @param T The specific subtype of WebSocket [Frame] to filter and collect.
 * @param request The request data.
 * @param onConnected A callback function invoked after a successful connection.
 * @param block A callback function invoked for every incoming frame that matches the defined type [T].
 * @return A [HttpResult.Success] on success, or a [HttpResult.Error] encapsulating the caught exception.
 * @throws CancellationException If the calling coroutine is canceled.
 */
suspend inline fun <reified T: Frame> HttpClient.webSocket(
    request: HttpRequest,
    crossinline onConnected: suspend DefaultClientWebSocketSession.() -> Unit,
    crossinline block: suspend DefaultClientWebSocketSession.(T) -> Unit,
): HttpResult<Unit> = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        val query = request.queryMap.entries.joinToString(separator = "&") { [key, value] ->
            "${key.parameter.encodeURLQueryComponent()}=${value.encodeURLQueryComponent()}"
        }.let { if (it.isNotBlank()) "?$it" else "" }
        webSocket(urlString = "$baseWSUrl${request.url.path.encodeURLPath()}$query") {
            onConnected()
            incoming.consumeAsFlow()
                .filterIsInstance<T>()
                .collect { frame -> block(frame) }
        }
        HttpResult.Success(data = Unit)
    }.getOrElse { HttpResult.Error(error = it) }
}

/** The active base URL evaluated at runtime. */
@PublishedApi
internal val baseUrl: String = if (developmentMode) "${URLProtocol.HTTP.name}://$DEV_HOST" else "${URLProtocol.HTTPS.name}://${ServerConfig.HOST}"

/** The active base WebSocket URL evaluated at runtime. */
@PublishedApi
internal val baseWSUrl: String = if (developmentMode) "${URLProtocol.WS.name}://$DEV_HOST" else "${URLProtocol.WSS.name}://${ServerConfig.HOST}"
