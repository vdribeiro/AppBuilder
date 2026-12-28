package com.app.builder.core.kotlin

/**
 * Returns the enum entry of type [T] matching this string, or `null` if no match is found.
 * Matching is case-insensitive and automatically handles spaces by converting them to underscores.
 *
 * @param T The type of the enum.
 * @return The enum entry of type [T] matching this string, or `null` if no match is found.
 */
inline fun <reified T: Enum<T>> String.toEnumOrNull(): T? =
    enumValues<T>().firstOrNull { it.name.equals(other = replace(oldChar = ' ', newChar = '_'), ignoreCase = true) }
