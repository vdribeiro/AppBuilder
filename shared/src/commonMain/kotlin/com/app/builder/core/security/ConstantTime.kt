package com.app.builder.core.security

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
