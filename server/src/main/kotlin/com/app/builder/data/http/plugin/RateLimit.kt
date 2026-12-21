package com.app.builder.data.http.plugin

import kotlin.time.Duration.Companion.milliseconds
import androidx.annotation.VisibleForTesting
import io.ktor.http.HttpHeaders
import io.ktor.http.auth.AuthScheme
import io.ktor.http.auth.HttpAuthHeader
import io.ktor.server.application.Application
import io.ktor.server.application.ApplicationCall
import io.ktor.server.application.install
import io.ktor.server.auth.parseAuthorizationHeader
import io.ktor.server.plugins.origin
import io.ktor.server.plugins.ratelimit.RateLimit
import io.ktor.server.plugins.ratelimit.RateLimitName
import io.ktor.server.plugins.ratelimit.RateLimiter
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.platform.Env
import com.app.builder.core.security.createVerifier
import com.app.builder.core.telemetry.Telemetry
import com.auth0.jwt.JWTVerifier

/**
 * Installs and configures the [RateLimit] plugin for the Ktor [Application].
 */
fun Application.installRateLimit() {
    val trustedProxyHops: Int = Env.trustedProxyHops
    if (!Env.developmentMode && trustedProxyHops <= 0) {
        Telemetry.info(tag = TAG, message = "TRUSTED_PROXY_HOPS is not set, every caller shares a single rate limit bucket")
    }

    val verifier: JWTVerifier = createVerifier()

    install(plugin = RateLimit) {
        global {
            rateLimiter { _, _ ->
                RateLimiter.default(
                    limit = ServerConfigs.value.rateLimiterLimit,
                    refillPeriod = ServerConfigs.value.rateLimiterRefillPeriod.milliseconds
                )
            }
            requestKey { call -> call.getRequestKey(verifier = verifier, trustedProxyHops = trustedProxyHops) }
        }
        register(name = RateLimitName(name = RATE_LIMIT_PROBE)) {
            rateLimiter { _, _ ->
                RateLimiter.default(
                    limit = ServerConfigs.value.rateLimiterProbeLimit,
                    refillPeriod = ServerConfigs.value.rateLimiterProbeRefillPeriod.milliseconds
                )
            }
            requestKey { call -> call.getRequestKey(verifier = verifier, trustedProxyHops = trustedProxyHops) }
        }
        register(name = RateLimitName(name = RATE_LIMIT_BROADCAST)) {
            rateLimiter { _, _ ->
                RateLimiter.default(
                    limit = ServerConfigs.value.rateLimiterBroadcastLimit,
                    refillPeriod = ServerConfigs.value.rateLimiterBroadcastRefillPeriod.milliseconds
                )
            }
            requestKey { call -> call.getRequestKey(verifier = verifier, trustedProxyHops = trustedProxyHops) }
        }
    }
}

/**
 * Retrieves the key a rate limiter buckets this call under: the user of a bearer token that [verifier] accepts, otherwise the caller's address.
 *
 * @receiver [ApplicationCall] The context of the call.
 * @param verifier The verifier the bearer token must pass, so a forged or expired token falls back to the address.
 * @param trustedProxyHops How many reverse proxies sit in front of this server.
 * @return The user or the address to bucket the caller under.
 */
private fun ApplicationCall.getRequestKey(verifier: JWTVerifier, trustedProxyHops: Int): String {
    val token = (request.parseAuthorizationHeader() as? HttpAuthHeader.Single)
        ?.takeIf { it.authScheme.equals(other = AuthScheme.Bearer, ignoreCase = true) }
        ?.blob
    val userUuid = token?.let { runCatching { verifier.verify(it).subject }.getOrNull() }
    return userUuid?.let { "$USER_KEY_PREFIX$it" } ?: resolveRequestKey(
        forwardedFor = request.headers[HttpHeaders.XForwardedFor],
        trustedProxyHops = trustedProxyHops,
        remoteAddress = request.origin.remoteAddress
    )
}

/**
 * Resolves the caller's address from the socket address and the forwarding chain.
 *
 * @param forwardedFor The raw `X-Forwarded-For` header, if any.
 * @param trustedProxyHops How many reverse proxies sit in front of this server. Zero disables the header entirely.
 * @param remoteAddress The address the request was received from, used whenever the chain cannot be trusted or is shorter than the hop count.
 * @return The address to bucket the caller under.
 */
@VisibleForTesting(otherwise = VisibleForTesting.PRIVATE)
internal fun resolveRequestKey(forwardedFor: String?, trustedProxyHops: Int, remoteAddress: String): String {
    if (trustedProxyHops <= 0) return remoteAddress
    val forwarded = forwardedFor
        ?.split(',')
        ?.map { it.trim() }
        ?.filter { it.isNotEmpty() }
        .orEmpty()
    return forwarded.getOrNull(index = forwarded.size - trustedProxyHops) ?: remoteAddress
}

private const val TAG = "RateLimit"

/** Prefix of the key of a user's bucket, keeping it apart from the address keys. */
private const val USER_KEY_PREFIX = "user:"

/*** Name of the probe rate-limiting. */
const val RATE_LIMIT_PROBE = "probe"
/*** Name of the broadcast rate-limiting. */
const val RATE_LIMIT_BROADCAST = "broadcast"
