package com.app.builder.data.http.plugin

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import io.ktor.client.request.get
import io.ktor.client.request.header
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.server.response.respondText
import io.ktor.server.routing.get
import io.ktor.server.routing.routing
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.security.createAccessToken
import com.app.builder.core.security.uuid
import com.app.builder.test.TestCase
import com.auth0.jwt.JWT
import com.auth0.jwt.algorithms.Algorithm

class RateLimitTest: TestCase() {

    /** Verifies that the header is ignored entirely when no proxy is trusted, so a caller reaching the server directly cannot mint a bucket of its own. */
    @Test
    fun resolveRequestKeyIgnoresTheHeaderWithoutATrustedProxy() = runUnitTest {
        assertEquals(expected = "10.0.0.1", actual = resolveRequestKey(forwardedFor = "1.2.3.4", trustedProxyHops = 0, remoteAddress = "10.0.0.1"))
        assertEquals(expected = "10.0.0.1", actual = resolveRequestKey(forwardedFor = "1.2.3.4", trustedProxyHops = -1, remoteAddress = "10.0.0.1"))
    }

    /** Verifies that a single trusted proxy resolves to the rightmost entry, which is the only one the caller cannot write. */
    @Test
    fun resolveRequestKeyTakesWhatTheNearestProxySaw() = runUnitTest {
        assertEquals(expected = "1.2.3.4", actual = resolveRequestKey(forwardedFor = "1.2.3.4", trustedProxyHops = 1, remoteAddress = "10.0.0.1"))
        // Anything the caller forges is pushed left by the proxy appending the peer it actually saw.
        assertEquals(expected = "1.2.3.4", actual = resolveRequestKey(forwardedFor = "9.9.9.9, 1.2.3.4", trustedProxyHops = 1, remoteAddress = "10.0.0.1"))
        assertEquals(expected = "1.2.3.4", actual = resolveRequestKey(forwardedFor = "evil, 8.8.8.8, 1.2.3.4", trustedProxyHops = 1, remoteAddress = "10.0.0.1"))
    }

    /** Verifies that a second trusted proxy steps one further left, so a CDN in front of the gateway still resolves the real caller. */
    @Test
    fun resolveRequestKeyStepsBackOnePerTrustedHop() = runUnitTest {
        assertEquals(expected = "1.2.3.4", actual = resolveRequestKey(forwardedFor = "1.2.3.4, 172.16.0.9", trustedProxyHops = 2, remoteAddress = "10.0.0.1"))
        assertEquals(expected = "1.2.3.4", actual = resolveRequestKey(forwardedFor = "evil, 1.2.3.4, 172.16.0.9", trustedProxyHops = 2, remoteAddress = "10.0.0.1"))
    }

    /** Verifies that anything unusable falls back to the socket address rather than keying on whatever the caller supplied. */
    @Test
    fun resolveRequestKeyFallsBackToTheSocketAddress() = runUnitTest {
        assertEquals(expected = "10.0.0.1", actual = resolveRequestKey(forwardedFor = null, trustedProxyHops = 1, remoteAddress = "10.0.0.1"))
        assertEquals(expected = "10.0.0.1", actual = resolveRequestKey(forwardedFor = "", trustedProxyHops = 1, remoteAddress = "10.0.0.1"))
        assertEquals(expected = "10.0.0.1", actual = resolveRequestKey(forwardedFor = " , , ", trustedProxyHops = 1, remoteAddress = "10.0.0.1"))
        // A chain shorter than the configured hops means the topology is not what was declared, so the header is not used.
        assertEquals(expected = "10.0.0.1", actual = resolveRequestKey(forwardedFor = "1.2.3.4", trustedProxyHops = 2, remoteAddress = "10.0.0.1"))
    }

    /** Verifies that the installed limiter ignores a caller-supplied forwarding header, so two callers reaching the server directly share one bucket rather than minting their own. */
    @Test
    fun callersCannotMintTheirOwnBucketWithAForwardingHeader() = runServerTest {
        // Lowered so the test spends its time on the assertion rather than on exhausting the production limit. Reset by the harness after each test.
        ServerConfigs.set { it.copy(rateLimiterLimit = 3) }
        application {
            installRateLimit()
            routing { get(path = "/test") { call.respondText(text = "ok") } }
        }
        val client = createClient(token = null)
        val limit = ServerConfigs.value.rateLimiterLimit

        repeat(times = limit) {
            assertEquals(expected = HttpStatusCode.OK, actual = client.get(urlString = "/test") { header(HttpHeaders.XForwardedFor, "1.1.1.1") }.status)
        }
        assertEquals(expected = HttpStatusCode.TooManyRequests, actual = client.get(urlString = "/test") { header(HttpHeaders.XForwardedFor, "1.1.1.1") }.status)

        // A different forwarded address does not get a fresh bucket, because the header is not trusted.
        assertEquals(expected = HttpStatusCode.TooManyRequests, actual = client.get(urlString = "/test") { header(HttpHeaders.XForwardedFor, "2.2.2.2") }.status)
    }

    /** Verifies that a limit changed after the limiter is installed applies to the buckets created afterward. */
    @Test
    fun newBucketsFollowTheConfiguredLimit() = runServerTest {
        application {
            installRateLimit()
            routing { get(path = "/test") { call.respondText(text = "ok") } }
        }
        startApplication()
        ServerConfigs.set { it.copy(rateLimiterLimit = 2) }
        val client = createClient(token = null)

        repeat(times = 2) {
            assertEquals(expected = HttpStatusCode.OK, actual = client.get(urlString = "/test").status)
        }
        assertEquals(expected = HttpStatusCode.TooManyRequests, actual = client.get(urlString = "/test").status)
    }

    /** Verifies that authenticated callers sharing an address get a bucket each, keyed by their user. */
    @Test
    fun authenticatedCallersGetABucketEach() = runServerTest {
        ServerConfigs.set { it.copy(rateLimiterLimit = 2) }
        application {
            installRateLimit()
            routing { get(path = "/test") { call.respondText(text = "ok") } }
        }
        val first = createClient(token = assertNotNull(actual = createAccessToken(userUuid = uuid(), claimName = "test", claimValue = "test")))
        val second = createClient(token = assertNotNull(actual = createAccessToken(userUuid = uuid(), claimName = "test", claimValue = "test")))

        repeat(times = 2) {
            assertEquals(expected = HttpStatusCode.OK, actual = first.get(urlString = "/test").status)
        }
        assertEquals(expected = HttpStatusCode.TooManyRequests, actual = first.get(urlString = "/test").status)

        assertEquals(expected = HttpStatusCode.OK, actual = second.get(urlString = "/test").status)
        assertEquals(expected = HttpStatusCode.OK, actual = createClient(token = null).get(urlString = "/test").status)
    }

    /** Verifies that a token the verifier refuses does not get a bucket of its own, so a forged subject shares the bucket of its address. */
    @Test
    fun forgedTokensShareTheAddressBucket() = runServerTest {
        ServerConfigs.set { it.copy(rateLimiterLimit = 2) }
        application {
            installRateLimit()
            routing { get(path = "/test") { call.respondText(text = "ok") } }
        }
        val forged = JWT.create().withSubject(uuid().toString()).sign(Algorithm.HMAC512("not the secret"))

        repeat(times = 2) {
            assertEquals(expected = HttpStatusCode.OK, actual = createClient(token = null).get(urlString = "/test").status)
        }
        assertEquals(expected = HttpStatusCode.TooManyRequests, actual = createClient(token = forged).get(urlString = "/test").status)
    }
}
