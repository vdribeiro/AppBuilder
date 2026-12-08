package com.app.builder.domain.route

import kotlin.test.Test
import kotlin.test.assertEquals
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.http.HttpStatusCode
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import com.app.builder.domain.usecase.Outcome
import com.app.builder.test.TestCase
import com.app.builder.test.unstamped

class ResponseTest: TestCase() {

    /** Verifies that dataOrRespond() passes the data of a success through and answers each failure with its status code and message. */
    @Test
    fun dataOrRespond() = runServerTest {
        val outcomes = mapOf(
            "success" to Outcome.Success(data = "data"),
            "invalid" to Outcome.Invalid,
            "rejected" to Outcome.Rejected,
            "not-found" to Outcome.NotFound,
            "conflict" to Outcome.Conflict,
            "error" to Outcome.Error,
        )
        installRouting()
        application {
            routing {
                get("/test/outcome/{name}") {
                    val outcome = outcomes.getValue(key = call.parameters["name"].orEmpty())
                    val data = call.getOrRespond(outcome = outcome, conflict = "Custom conflict") ?: return@get
                    call.respondSafely(status = HttpStatusCode.OK, message = data)
                }
            }
        }

        val client = createClient(token = null)
        val expected = mapOf(
            "success" to (HttpStatusCode.OK to "data"),
            "invalid" to (HttpStatusCode.BadRequest to "Invalid request"),
            "rejected" to (HttpStatusCode.Unauthorized to "Unauthorized"),
            "not-found" to (HttpStatusCode.NotFound to "Not found"),
            "conflict" to (HttpStatusCode.Conflict to "Custom conflict"),
            "error" to (HttpStatusCode.InternalServerError to "Internal server error"),
        )
        expected.forEach { [name, response] ->
            val actual = client.get(urlString = "/test/outcome/$name")
            assertEquals(expected = response.first, actual = actual.status, message = name)
            assertEquals(expected = response.second, actual = actual.body<String>().unstamped(), message = name)
        }
    }

    /** A response body no serializer is registered for. */
    private class Unserializable

    /** Verifies that respondSafely() returns null instead of throwing when the body cannot be serialized, leaving the call free for another response. */
    @Test
    fun respondSafelyReturnsNullWhenTheResponseFails() = runServerTest {
        installRouting()
        application {
            routing {
                get("/test/unserializable") {
                    call.respondSafely(status = HttpStatusCode.OK, message = Unserializable()) ?: call.respondSafely(status = HttpStatusCode.InternalServerError, message = "fallback")
                }
            }
        }

        val response = createClient(token = null).get(urlString = "/test/unserializable")

        assertEquals(expected = HttpStatusCode.InternalServerError, actual = response.status)
        assertEquals(expected = "fallback", actual = response.body<String>().unstamped())
    }
}
