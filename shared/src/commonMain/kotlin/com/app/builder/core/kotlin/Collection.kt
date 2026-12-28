package com.app.builder.core.kotlin

/**
 * Returns a list with [element] added at the end if it is not present, otherwise with its first occurrence removed.
 *
 * @param element Element to add or remove.
 * @return The changed list.
 */
fun <V> Iterable<V>.toggled(element: V): List<V> =
    if (contains(element = element)) minus(element = element) else plus(element = element)
