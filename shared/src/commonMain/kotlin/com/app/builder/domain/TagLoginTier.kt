package com.app.builder.domain

import kotlinx.serialization.Serializable

/** What a login with a tag takes, from the weakest to the strongest. */
@Serializable
enum class TagLoginTier {
    /** The tag alone. */
    TAG,
    /** The tag and the PIN of the account. */
    PIN
}
