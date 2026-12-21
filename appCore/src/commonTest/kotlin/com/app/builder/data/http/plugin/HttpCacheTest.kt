package com.app.builder.data.http.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.respond
import io.ktor.client.request.get
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import com.app.builder.data.http.TestEngine
import com.app.builder.data.http.baseUrl
import com.app.builder.test.TestCase

class HttpCacheTest: TestCase() {

    /** Verifies a second identical request is served from the cache instead of hitting the network. */
    @Test
    fun servesSecondRequestFromCache() = runUnitTest {
        var callCount = 0
        val client = HttpClient(engine = TestEngine {
            callCount++
            respond(
                content = "cached",
                headers = headersOf(HttpHeaders.CacheControl to listOf("max-age=60"))
            )
        }) {
            installHttpCache()
        }

        client.get(urlString = "$baseUrl/cache")
        client.get(urlString = "$baseUrl/cache")

        assertEquals(expected = 1, actual = callCount)
    }

    /** Verifies that a response without a `Cache-Control` header is not cached, and every request hits the network. */
    @Test
    fun doesNotCacheResponseWithoutCacheControlHeader() = runUnitTest {
        var callCount = 0
        val client = HttpClient(engine = TestEngine {
            callCount++
            respond(content = "not-cached")
        }) {
            installHttpCache()
        }

        client.get(urlString = "$baseUrl/no-cache-control")
        client.get(urlString = "$baseUrl/no-cache-control")

        assertEquals(expected = 2, actual = callCount)
    }

    /** Verifies that a response with a `no-store` directive is not cached. */
    @Test
    fun doesNotCacheResponseWithNoStoreDirective() = runUnitTest {
        var callCount = 0
        val client = HttpClient(engine = TestEngine {
            callCount++
            respond(
                content = "not-cached",
                headers = headersOf(HttpHeaders.CacheControl to listOf("no-store"))
            )
        }) {
            installHttpCache()
        }

        client.get(urlString = "$baseUrl/no-store")
        client.get(urlString = "$baseUrl/no-store")

        assertEquals(expected = 2, actual = callCount)
    }

    /** Verifies that a `no-cache` response carrying an `ETag` is revalidated on the next request with `If-None-Match`, and that a 304 answer is served from the cache. */
    @Test
    fun revalidatesNoCacheResponseByETag() = runUnitTest {
        val eTag = "\"v1\""
        val headers = headersOf(HttpHeaders.ETag to listOf(eTag), HttpHeaders.CacheControl to listOf("no-cache"))
        val sentTags = mutableListOf<String?>()
        val client = HttpClient(engine = TestEngine { request ->
            sentTags += request.headers[HttpHeaders.IfNoneMatch]
            when (request.headers[HttpHeaders.IfNoneMatch]) {
                eTag -> respond(content = "", status = HttpStatusCode.NotModified, headers = headers)
                else -> respond(content = "cached", headers = headers)
            }
        }) {
            installHttpCache()
        }

        client.get(urlString = "$baseUrl/etag")
        val revalidated = client.get(urlString = "$baseUrl/etag")

        assertEquals(expected = listOf(null, eTag), actual = sentTags)
        assertEquals(expected = "cached", actual = revalidated.bodyAsText())
    }
}
