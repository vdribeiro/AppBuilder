package com.app.builder.domain

import kotlin.time.Instant
import kotlin.uuid.Uuid
import kotlinx.serialization.Serializable
import com.app.builder.core.locale.now
import com.app.builder.core.security.uuid

/**
 * A registered code: a physical code, such as an NFC tag, and what its instruction does.
 *
 * @property uuid The unique, immutable identifier for this registered code.
 * @property modifiedAt The timestamp indicating when this registered code was last updated.
 * @property receivedAt The timestamp at which the server last stored this registered code, set by the server and `null` until then.
 * @property deletedAt The timestamp indicating when this registered code was deleted.
 * @property type The kind of code.
 * @property identifier What tells the code apart from every other code of its [type].
 * @property instruction What the instruction of the code does.
 * @property entityType The type of entity the instruction acts on.
 * @property entityUuid The unique identifier of the entity the instruction acts on, or `null` when it acts on the type alone. The user of the account for an account.
 * @property latitude The latitude in degrees of the place the code stays in, or `null` for a code without a place.
 * @property longitude The longitude in degrees of the place the code stays in, or `null` for a code without a place.
 */
@Serializable
data class RegisteredCode(
    val uuid: Uuid = uuid(),
    val modifiedAt: Instant = now(),
    val receivedAt: Instant? = null,
    val deletedAt: Instant? = null,
    val type: Type = Type.NFC,
    val identifier: String,
    val instruction: Instruction,
    val entityType: EntityType,
    val entityUuid: Uuid? = null,
    val latitude: Double? = null,
    val longitude: Double? = null,
) {
    /** Whether the values can be stored: an [identifier] that is not blank and no longer than [MAX_IDENTIFIER_LENGTH], and a [latitude] and a [longitude] that are both set or both `null` and within their ranges. */
    val valid: Boolean
        get() = identifier.isNotBlank() &&
                identifier.length <= MAX_IDENTIFIER_LENGTH &&
                (latitude == null) == (longitude == null) &&
                (latitude == null || latitude in -90.0..90.0) &&
                (longitude == null || longitude in -180.0..180.0)

    /** Whether the instruction logs in to an account: it opens one account. */
    val login: Boolean
        get() = instruction == Instruction.OPEN && entityType == EntityType.ACCOUNT && entityUuid != null

    /** The kinds of code. */
    @Serializable
    enum class Type {
        /** An NFC tag, identified by its serial number. */
        NFC
    }

    /** What the instruction of a code does. */
    @Serializable
    enum class Instruction {
        /** Opens the list of an entity type, or one entity of it. Opening an account logs in to it. */
        OPEN,
        /** Creates a new entity of an entity type. */
        CREATE
    }

    companion object {
        /** The most characters an [identifier] can have. */
        const val MAX_IDENTIFIER_LENGTH = 128
    }
}
