package com.app.builder.data.http.plugin

import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.cors.routing.CORS
import com.app.builder.core.platform.Env
import com.app.builder.data.http.Header
import com.app.builder.data.http.URL.Companion.DEV_HOST

/** Configures Cross-Origin Resource Sharing (CORS) for the Ktor server. */
fun Application.installCors() {
    install(plugin = CORS) {
        when {
            Env.developmentMode -> {
                allowHost(host = "localhost:8010")
                allowHost(host = DEV_HOST)
            }

            else -> Env.corsHosts.forEach { allowHost(host = it, schemes = listOf("https")) }
        }

        allowHeaders { true }
        exposeHeader(header = HttpHeaders.ETag)
        exposeHeader(header = Header.ServerArriveUtc.header)
        exposeHeader(header = Header.ServerSentUtc.header)
        exposeHeader(header = Header.UpdateLink.header)

        listOf(
            HttpMethod.Options,
            HttpMethod.Head,
            HttpMethod.Get,
            HttpMethod.Post,
        ).forEach { allowMethod(method = it) }

        allowNonSimpleContentTypes = true
    }
}
