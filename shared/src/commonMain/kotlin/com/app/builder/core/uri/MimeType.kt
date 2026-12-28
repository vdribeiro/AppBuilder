package com.app.builder.core.uri

/**
 * Checks if this string is a mime type, with a major and a minor part.
 *
 * @return `true` if it is a mime type.
 */
fun String.isMimeType(): Boolean = mimeTypePattern.matches(input = this)

/** A mime type with a major and a minor part. */
private val mimeTypePattern: Regex = Regex(pattern = "[^\\s/]+/[^\\s/]+")
