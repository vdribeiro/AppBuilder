package com.app.builder.domain.file

/**
 * Formats a size in bytes into the largest unit that keeps it readable.
 *
 * @receiver The size, in bytes.
 * @return The formatted size, such as `1.2 MB`.
 */
fun Long.toReadableSize(): String {
    var size = this.toDouble()
    var unit = 0
    while (size >= 1024 && unit < SIZE_UNITS.lastIndex) {
        size /= 1024
        unit++
    }
    val rounded = (size * 10).toLong() / 10.0
    return "$rounded ${SIZE_UNITS[unit]}"
}

/** Size units, from bytes upwards, each one 1024 times the previous. */
private val SIZE_UNITS = listOf("B", "KB", "MB", "GB")
