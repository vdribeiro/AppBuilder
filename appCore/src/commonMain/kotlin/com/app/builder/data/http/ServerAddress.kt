package com.app.builder.data.http

import io.ktor.http.URLProtocol
import io.ktor.http.Url
import com.app.builder.ServerConfig
import com.app.builder.core.coroutine.StateHolder
import com.app.builder.core.kotlin.hasUriScheme
import com.app.builder.core.kotlin.isUri
import com.app.builder.core.platform.developmentMode
import com.app.builder.data.http.URL.Companion.DEV_HOST

/**
 * Holds the address of the server that requests are sent to: a scheme, a host and an optional port, such as `https://example.com`.
 * The initial value is the address built into the app.
 */
object ServerAddress: StateHolder<String>(
    initialValue = if (developmentMode) "${URLProtocol.HTTP.name}://$DEV_HOST" else "${URLProtocol.HTTPS.name}://${ServerConfig.HOST}"
) {
    /**
     * Reads an address as typed by a user. Without a scheme it is taken as HTTPS, and the default port of the scheme is left out.
     *
     * @param value The address as typed.
     * @param httpAllowed Whether an HTTP address is valid.
     * @return The address, or `null` when [value] is not a valid one.
     */
    fun parse(value: String, httpAllowed: Boolean = developmentMode): String? {
        val text = value.trim().lowercase().removeSuffix(suffix = "/")
        val address = if (text.hasUriScheme()) text else "${URLProtocol.HTTPS.name}://$text"
        if (!address.isUri() || address.substringAfter(delimiter = "://").any { it in "/?#@" }) return null

        val url = runCatching { Url(urlString = address) }.getOrNull() ?: return null
        val protocols = if (httpAllowed) listOf(URLProtocol.HTTPS, URLProtocol.HTTP) else listOf(URLProtocol.HTTPS)
        if (url.protocol !in protocols) return null
        val port = if (url.port == url.protocol.defaultPort) "" else ":${url.port}"
        return "${url.protocol.name}://${url.host}$port"
    }
}
