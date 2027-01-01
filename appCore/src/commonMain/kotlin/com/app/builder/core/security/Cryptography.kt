package com.app.builder.core.security

import kotlinx.coroutines.withContext
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.telemetry.Telemetry

/**
 * Encrypts the provided plain text.
 *
 * @param content The plain text to encrypt.
 * @return A Base64 encoded encrypted string, or null if encryption fails.
 */
suspend fun encrypt(content: String): String? = withContext(context = Dispatcher.Default) {
    runSuspendCatching {
        encryptContent(content = content)
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to encrypt", throwable = it)
    }.getOrNull()
}

/**
 * Decrypts the provided Base64 encoded encrypted text.
 *
 * @param content The Base64 encoded string to decrypt.
 * @return The decrypted plain text, or null if decryption fails.
 */
suspend fun decrypt(content: String): String? = withContext(context = Dispatcher.Default) {
    runSuspendCatching {
        decryptContent(content = content)
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to decrypt", throwable = it)
    }.getOrNull()
}

/**
 * Generates a cryptographic hash of the provided content.
 *
 * @param content The data to hash.
 * @return The generated hash as a lowercase hex string, or null if hashing fails.
 */
suspend fun hash(content: String): String? = withContext(context = Dispatcher.Default) {
    runSuspendCatching {
        sha256(content = content).toHexString()
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to hash", throwable = it)
    }.getOrNull()
}

/**
 * Generates a cryptographic hash of a content held on the device.
 *
 * @param path The absolute path of the content, or its storage key on platforms without a file system.
 * @return The generated hash as a lowercase hex string, or null if there is no content at [path] or hashing fails.
 */
suspend fun hashContent(path: String): String? = withContext(context = Dispatcher.Default) {
    runSuspendCatching {
        sha256Content(path = path).toHexString()
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to hash content", throwable = it)
    }.getOrNull()
}

/**
 * Derives a key from a password using PBKDF2-HMAC-SHA256.
 *
 * @param password The password to derive from.
 * @param salt The per-entry salt, which must not be empty.
 * @return The derived key as a lowercase hex string, or null if [salt] is empty or derivation fails.
 */
suspend fun deriveKey(password: String, salt: String): String? = withContext(context = Dispatcher.Default) {
    runSuspendCatching {
        require(value = salt.isNotEmpty()) { "Salt must not be empty" }
        pbkdf2(password = password, salt = salt, rounds = DERIVATION_ROUNDS, size = DERIVED_KEY_SIZE).toHexString()
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to derive key", throwable = it)
    }.getOrNull()
}

private const val TAG = "Cryptography"

/** The number of PBKDF2 rounds. */
private const val DERIVATION_ROUNDS = 600_000
/** The size, in bits, of the derived key. */
private const val DERIVED_KEY_SIZE = 256
