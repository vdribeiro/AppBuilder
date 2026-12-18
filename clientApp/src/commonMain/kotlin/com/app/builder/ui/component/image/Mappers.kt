package com.app.builder.ui.component.image

import appbuilder.clientapp.generated.resources.Res
import com.app.builder.core.platform.OS
import com.app.builder.core.platform.platform
import com.app.builder.data.resource.ImageResource
import com.app.builder.ui.core.image.Image

/**
 * Convert an [ImageResource] to an [Image].
 *
 * @return converted image.
 */
fun ImageResource.toImage(): Image = Image(
    url = url,
    path = path?.takeIf { platform.os == OS.Android || platform.os == OS.Ios }?.let { Res.getUri(path = it) },
    drawable = drawable
)