package com.app.builder.data.http.plugin

import io.ktor.http.HttpStatusCode
import io.ktor.server.application.Application
import io.ktor.server.application.PipelineCall
import io.ktor.server.application.createApplicationPlugin
import io.ktor.server.application.install
import io.ktor.server.application.isHandled
import io.ktor.server.response.respondText
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.now
import com.app.builder.core.platform.OS
import com.app.builder.core.platform.Property
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.Header

/** Configures a plugin to inject headers and validate outgoing and incoming network requests. */
fun Application.installInterceptor() {
    install(plugin = createApplicationPlugin(name = "Interceptor") {
        onCall { call ->
            val now = now().toString()
            call.headerIfAbsent(key = Header.ServerArriveUtc, value = now)
        }
        onCallValidators { call -> if (!call.isHandled) call.refuseOldAppVersion() }
        onCallRespond { call ->
            val now = now().toString()
            call.headerIfAbsent(key = Header.ServerName, value = Property.serverName)
            call.headerIfAbsent(key = Header.ServerVersion, value = Property.serverVersion)
            call.headerIfAbsent(key = Header.ServerSentUtc, value = now)
        }
    })
}

/**
 * Adds a header to the request only if it is not already present.
 *
 * @param key The name of the header.
 * @param value The value of the header.
 */
private fun PipelineCall.headerIfAbsent(key: Header, value: String?) {
    if (value != null && !response.headers.contains(key.header)) response.headers.append(name = key.header, value = value)
}

/**
 * Responds with 426 Upgrade Required when the app version of the request is older than [ServerConfigs.minClientVersion], with the update link of the app's operating system as a header.
 * A request without an app version number is let through.
 */
private suspend fun PipelineCall.refuseOldAppVersion() {
    val configs = ServerConfigs.value
    val appVersionNumber = request.headers[Header.AppVersionNumber.header]?.toLongOrNull() ?: return
    if (appVersionNumber >= configs.minClientVersion) return

    Telemetry.info(tag = TAG, message = "Refused app version number $appVersionNumber, older than ${configs.minClientVersion}")
    val os = OS.fromString(value = request.headers[Header.Os.header].orEmpty())
    headerIfAbsent(key = Header.UpdateLink, value = configs.updateLink(os = os))
    respondText(text = "App update required", status = HttpStatusCode.UpgradeRequired)
}

/**
 * Gets the address an app running on [os] is updated from.
 *
 * @receiver The configs holding the update links.
 * @param os The operating system of the app.
 * @return The update link, or `null` when [os] has none.
 */
private fun ServerConfigs.updateLink(os: OS): String? = when (os) {
    OS.Android -> updateLinkAndroid
    OS.Ios -> updateLinkIos
    OS.Mac -> updateLinkMac
    OS.Windows -> updateLinkWindows
    OS.Linux -> updateLinkLinux
    OS.Web, OS.Unknown -> ""
}.takeIf { it.isNotEmpty() }

private const val TAG = "Interceptor"
