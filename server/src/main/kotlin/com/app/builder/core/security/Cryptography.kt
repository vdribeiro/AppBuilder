package com.app.builder.core.security

import java.security.MessageDigest
import java.security.SecureRandom
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import io.ktor.utils.io.ByteReadChannel
import io.ktor.utils.io.readAvailable
import io.ktor.utils.io.writeFully
import io.ktor.utils.io.writer
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import org.springframework.security.crypto.bcrypt.BCrypt

/**
 * Hashes a text.
 *
 * @param content The text to hash.
 * @return The hex-encoded SHA-256 hash of [content].
 */
fun hash(content: String): String =
    MessageDigest.getInstance(DIGEST_ALGORITHM)
        .digest(content.encodeToByteArray())
        .toHexString()

/**
 * Hashes a content while [read] reads it, without holding it in memory.
 * Throws the failure of a [content] that fails before its end, unless [read] does not read that far.
 *
 * @param T The type of the value returned by [read].
 * @param content The content to hash.
 * @param read Reads the content, from the channel it receives.
 * @return The value returned by [read], and the hex-encoded SHA-256 hash of what was read of [content].
 */
suspend fun <T> hash(content: ByteReadChannel, read: suspend (ByteReadChannel) -> T): Pair<T, String> = coroutineScope {
    val digest = MessageDigest.getInstance(DIGEST_ALGORITHM)
    val hashing = writer {
        val buffer = ByteArray(size = BUFFER_SIZE)
        var count = content.readAvailable(buffer = buffer)
        while (count >= 0) {
            digest.update(buffer, 0, count)
            channel.writeFully(value = buffer, startIndex = 0, endIndex = count)
            count = content.readAvailable(buffer = buffer)
        }
        // A channel that failed reads as one that ended
        content.closedCause?.let { throw it }
    }
    val result = read(hashing.channel)
    // The writer is still waiting when the content was not read to its end
    hashing.job.cancelAndJoin()
    result to digest.digest().toHexString()
}

/**
 * Hashes a plaintext password securely.
 *
 * @param password The plaintext password to be hashed.
 * @return The securely hashed string containing the mathematically embedded random salt, or null if an error occurs.
 */
suspend fun hashPassword(password: String): String? = withContext(context = Dispatcher.Default) {
    runCatching {
        BCrypt.hashpw(password, BCrypt.gensalt())
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to hash password", throwable = it)
    }.getOrNull()
}

/**
 * Verifies a plaintext password against a securely stored hash.
 *
 * @param password The plaintext password provided during authentication.
 * @param hash The securely stored hash retrieved from the database to check against, or null to check against [placeholderHash] instead.
 * @return `true` if the password matches the hash, `false` otherwise, if the hash is malformed or if it is null.
 */
suspend fun verifyPassword(password: String, hash: String?): Boolean = withContext(context = Dispatcher.Default) {
    runCatching {
        BCrypt.checkpw(password, hash ?: placeholderHash) && hash != null
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to verify password hash", throwable = it)
    }.getOrDefault(defaultValue = false)
}

/**
 * Generates a random password of [length] characters, drawn with [SecureRandom] from letters and digits that cannot be mistaken for one another when read out.
 *
 * @param length The number of characters.
 * @return The password.
 */
fun createTemporaryPassword(length: Int): String {
    val random = SecureRandom()
    return String(chars = CharArray(size = length) { TEMPORARY_PASSWORD_ALPHABET[random.nextInt(TEMPORARY_PASSWORD_ALPHABET.length)] })
}

/**
 * Generates a random PIN of [length] digits, drawn with [SecureRandom].
 *
 * @param length The number of digits.
 * @return The PIN.
 */
fun createTemporaryPin(length: Int): String {
    val random = SecureRandom()
    return String(chars = CharArray(size = length) { '0' + random.nextInt(10) })
}

/**
 * Generates [size] random bytes with [SecureRandom] and encodes them as a hex string, two characters per byte.
 *
 * @param size The number of random bytes.
 * @return The hex-encoded string, or `null` if its creation fails.
 */
fun createHexString(size: Int): String? = runCatching {
    val bytes = ByteArray(size = size)
    SecureRandom().nextBytes(bytes)
    bytes.toHexString()
}.onFailure {
    Telemetry.error(tag = TAG, message = "Unable to create hex string", throwable = it)
}.getOrNull()

/** The hash of a random password, made with the same salt settings as [hashPassword]. */
private val placeholderHash: String by lazy { BCrypt.hashpw(uuid().toString(), BCrypt.gensalt()) }

/** The characters of a temporary password: letters and digits without 0, O, o, 1, I, l and L. */
private const val TEMPORARY_PASSWORD_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"

/** The hash algorithm of [hash]. */
private const val DIGEST_ALGORITHM = "SHA-256"

/** The number of bytes of a content hashed at a time. */
private const val BUFFER_SIZE = 8_192

private const val TAG = "Cryptography"
