package com.app.builder.core.security

import java.security.SecureRandom
import kotlinx.coroutines.withContext
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import org.springframework.security.crypto.bcrypt.BCrypt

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

/** The hash of a random password, made with the same salt settings as [hashPassword]. */
private val placeholderHash: String by lazy { BCrypt.hashpw(uuid().toString(), BCrypt.gensalt()) }

/** The characters of a temporary password: letters and digits without 0, O, o, 1, I, l and L. */
private const val TEMPORARY_PASSWORD_ALPHABET = "ABCDEFGHJKMNPQRSTUVWXYZabcdefghijkmnpqrstuvwxyz23456789"

private const val TAG = "Cryptography"
