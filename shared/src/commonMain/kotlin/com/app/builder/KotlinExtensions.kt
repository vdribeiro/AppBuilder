package com.app.builder

/**
 * Returns the enum entry of type [T] matching this string, or `null` if no match is found.
 * Matching is case-insensitive and automatically handles spaces by converting them to underscores.
 *
 * @param T The type of the enum.
 * @return The enum entry of type [T] matching this string, or `null` if no match is found.
 */
inline fun <reified T: Enum<T>> String.toEnumOrNull(): T? =
    enumValues<T>().firstOrNull { it.name.equals(other = replace(oldChar = ' ', newChar = '_'), ignoreCase = true) }

/**
 * Adds [element] if it is not present, otherwise removes it.
 *
 * @param element Element to add or remove.
 * @return The changed [Iterable].
 */
fun <V> Iterable<V>.plusOrMinus(element: V): Collection<V> =
    if (contains(element = element)) minus(element = element) else plus(element = element)

/**
 * Compares this string with [other] in a time that depends only on their lengths, not on where they first differ.
 *
 * @param other The string to compare with.
 * @return `true` if both strings are equal.
 */
fun String.contentEqualsInConstantTime(other: String): Boolean {
    if (length != other.length) return false
    var difference = 0
    for (index in indices) difference = difference or (this[index].code xor other[index].code)
    return difference == 0
}

/**
 * Checks if this string is a mime type, with a major and a minor part.
 *
 * @return `true` if it is a mime type.
 */
fun String.isMimeType(): Boolean = mimeTypePattern.matches(input = this)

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

/** A mime type with a major and a minor part. */
private val mimeTypePattern: Regex = Regex(pattern = "[^\\s/]+/[^\\s/]+")

/** The scheme at the start of a URI, not followed by a digit so that a host with a port has none. */
private val uriSchemePattern: Regex = Regex(pattern = "^[A-Za-z][A-Za-z0-9+.-]*:(?!\\d)")

/** A web address: a scheme, then a host with at least two labels, `localhost` or an IPv6 address, an optional port and an optional path, query or fragment. */
private val webUriPattern: Regex = Regex(pattern = "^[A-Za-z]+://([^/?#@\\s]*@)?(localhost|\\[[0-9A-Fa-f:.]+]|[A-Za-z0-9-]+(\\.[A-Za-z0-9-]+)+)(:\\d{1,5})?([/?#]\\S*)?$")

/** Any other URI: a scheme followed by at least one character, without whitespace. */
private val otherUriPattern: Regex = Regex(pattern = "^[A-Za-z][A-Za-z0-9+.-]*:\\S+$")
