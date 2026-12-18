package com.app.builder.ui.component.image

import appbuilder.clientapp.generated.resources.Res
import com.app.builder.core.platform.OS
import com.app.builder.core.platform.platform
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.resource.ImageResource
import com.app.builder.ui.core.image.Image

/**
 * Convert an [ImageResource] to an [Image].
 *
 * @return converted image.
 */
fun ImageResource.toImage(): Image = Image(
    url = url,
    path = path?.takeIf { platform.os == OS.Android || platform.os == OS.Ios }?.let { path ->
        runCatching { Res.getUri(path = path) }
            .onFailure { Telemetry.error(tag = "Image", message = "Unable to find image: $path", throwable = it) }
            .getOrNull()
    },
    drawable = drawable
)