package com.app.builder.domain.account

import kotlinx.serialization.Serializable

/** What an account's tag needs to log in, from the weakest to the strongest. */
@Serializable
enum class TagLoginTier {
    /** The tag alone is enough. */
    TAG,
    /** The tag also needs the PIN of the account. */
    PIN
}
