package com.app.builder.data.http.plugin

import io.ktor.server.application.Application
import io.ktor.server.application.install
import io.ktor.server.plugins.bodylimit.RequestBodyLimit
import io.ktor.server.request.path
import com.app.builder.core.config.ServerConfigs
import com.app.builder.data.http.URL
import com.app.builder.domain.route.isMultipart

/**
 * Installs a limit on the size of request bodies: [ServerConfigs.maxBodySize], plus [ServerConfigs.maxFileSize] when the body carries the content of a file.
 * A bigger body is refused with 413 Payload Too Large.
 */
fun Application.installBodyLimit() {
    install(plugin = RequestBodyLimit) {
        bodyLimit { call ->
            when {
                call.request.path() == URL.Files.path && call.isMultipart() -> ServerConfigs.value.maxBodySize + ServerConfigs.value.maxFileSize
                else -> ServerConfigs.value.maxBodySize
            }
        }
    }
}
