package com.app.builder.test

import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import com.app.builder.data.serializer.decodeFromJson
import com.app.builder.data.serializer.encodeToJson
import com.app.builder.domain.authentication.Authentication
import com.app.builder.domain.usecase.Outcome
import com.app.builder.domain.usecase.authentication.LoginOutcome

/**
 * Asserts that this outcome succeeded and unwraps it.
 *
 * @receiver The outcome of a use case.
 * @return The data of the successful outcome.
 */
internal fun <T> Outcome<T>.successData(): T = assertIs<Outcome.Success<T>>(value = this).data

/**
 * Asserts that this login succeeded and unwraps it.
 *
 * @receiver The outcome of a login.
 * @return The authentication of the successful login.
 */
internal fun LoginOutcome.authentication(): Authentication = assertIs<LoginOutcome.Success>(value = this).authentication

/**
 * Copies this value without the `receivedAt` the server stamps on every stored row, at any depth.
 *
 * @return This value with every `receivedAt` removed.
 */
internal inline fun <reified T> T.unstamped(): T {
    val element = assertNotNull(actual = encodeToJson(value = this), message = "Unable to encode $this")
    return assertNotNull(actual = decodeFromJson<T>(value = element.withoutReceivedAt()), message = "Unable to decode $element")
}

/**
 * Removes every `receivedAt` from this JSON element, at any depth.
 *
 * @return This element without `receivedAt`.
 */
@PublishedApi
internal fun JsonElement.withoutReceivedAt(): JsonElement = when (this) {
    is JsonObject -> JsonObject(content = filterKeys { it != "receivedAt" }.mapValues { it.value.withoutReceivedAt() })
    is JsonArray -> JsonArray(content = map { it.withoutReceivedAt() })
    else -> this
}
