package com.app.builder.data.http

import io.ktor.http.HttpStatusCode
import com.app.builder.data.http.plugin.UnsuccessfulStatusException

/**
 * Represents the outcome of a network request, encapsulating either a successful response payload or a caught exception.
 *
 * @param T The expected domain model type contained within a successful response.
 */
sealed interface HttpResult<T> {

    /**
     * Indicates a successful network operation where data was retrieved and decoded.
     *
     * @param T The expected domain model type.
     * @property data The parsed domain returned by the server.
     */
    data class Success<T>(val data: T): HttpResult<T>

    /**
     * Indicates a failed network operation resulting from connectivity issues, server anomalies, or parsing errors.
     *
     * @param T The expected domain model type.
     * @property error The caught exception detailing the specific reason for the failure.
     */
    data class Error<T>(val error: Throwable): HttpResult<T>
}

/**
 * Checks whether the server answered this request with [HttpStatusCode.Gone].
 *
 * @return `true` if this is an [HttpResult.Error] caused by a 410 Gone response.
 */
fun HttpResult<*>.isGone(): Boolean = this is HttpResult.Error && (error as? UnsuccessfulStatusException)?.status == HttpStatusCode.Gone
