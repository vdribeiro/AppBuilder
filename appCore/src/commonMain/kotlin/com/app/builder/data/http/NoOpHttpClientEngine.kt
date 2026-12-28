package com.app.builder.data.http

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.HttpClientEngineConfig
import io.ktor.client.engine.callContext
import io.ktor.client.request.HttpRequestData
import io.ktor.client.request.HttpResponseData
import io.ktor.http.Headers
import io.ktor.http.HttpProtocolVersion
import io.ktor.http.HttpStatusCode
import io.ktor.util.date.GMTDate
import io.ktor.utils.io.ByteReadChannel
import com.app.builder.core.coroutine.Dispatcher

/** A no-op implementation of [HttpClientEngine]. */
object NoOpHttpClientEngine: HttpClientEngine {
    override suspend fun execute(data: HttpRequestData): HttpResponseData =
        HttpResponseData(
            statusCode = HttpStatusCode.NoContent,
            requestTime = GMTDate(),
            headers = Headers.Empty,
            version = HttpProtocolVersion.HTTP_2_0,
            body = ByteReadChannel.Empty,
            callContext = callContext()
        )

    override val config: HttpClientEngineConfig = HttpClientEngineConfig()
    override val dispatcher: CoroutineDispatcher = Dispatcher.IO
    override val coroutineContext: CoroutineContext = dispatcher + SupervisorJob()

    override fun close() {
        coroutineContext.cancel()
    }
}
