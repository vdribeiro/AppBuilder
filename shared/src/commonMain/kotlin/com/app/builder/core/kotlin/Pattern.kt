package com.app.builder.core.kotlin

/**
 * Checks if this string starts with a URI scheme. A name followed by a colon and a digit, such as a host with a port, has none.
 *
 * @return `true` if it starts with a URI scheme.
 */
fun String.hasUriScheme(): Boolean = uriSchemePattern.containsMatchIn(input = this)

/**
 * Checks if this string is a URI.
 * An `http` or `https` URI has to be a web address: a host with at least two labels, `localhost` or an IPv6 address, with an optional user, port, path, query and fragment.
 * Any other URI is a scheme followed by at least one character, without whitespace.
 *
 * @return `true` if it is a URI.
 */
fun String.isUri(): Boolean = when (substringBefore(delimiter = ':').lowercase()) {
    "http", "https" -> webUriPattern.matches(input = this)
    else -> otherUriPattern.matches(input = this)
}

/**
 * Checks if this string is an `https` web address, as checked by [isUri].
 *
 * @return `true` if it is an `https` web address.
 */
fun String.isHttpsUri(): Boolean = startsWith(prefix = "https://") && isUri()

/**
 * Checks if this string is a mime type, with a major and a minor part.
 *
 * @return `true` if it is a mime type.
 */
fun String.isMimeType(): Boolean = mimeTypePattern.matches(input = this)

/**
 * Removes every whitespace from this string.
 *
 * @return The string without whitespace.
 */
fun String.removeWhitespaces(): String = replace(regex = whitespacePattern, replacement = "")

/** The scheme at the start of a URI, not followed by a digit so that a host with a port has none. */
private val uriSchemePattern: Regex = Regex(pattern = "^[A-Za-z][A-Za-z0-9+.-]*:(?!\\d)")

/** A web address: a scheme, then a host with at least two labels, `localhost` or an IPv6 address, an optional port and an optional path, query or fragment. */
private val webUriPattern: Regex = Regex(pattern = "^[A-Za-z]+://([^/?#@\\s]*@)?(localhost|\\[[0-9A-Fa-f:.]+]|[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+)(:\\d{1,5})?([/?#]\\S*)?$")

/** Any other URI: a scheme followed by at least one character, without whitespace. */
private val otherUriPattern: Regex = Regex(pattern = "^[A-Za-z][A-Za-z0-9+.-]*:\\S+$")

/** A mime type with a major and a minor part. */
private val mimeTypePattern: Regex = Regex(pattern = "[^\\s/]+/[^\\s/]+")

/** One or more whitespace characters. */
private val whitespacePattern: Regex = Regex(pattern = "\\s+")
