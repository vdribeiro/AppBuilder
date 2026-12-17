package com.app.builder.domain.gateway.account

/** The result of a request that creates the tag secret of an account. */
sealed interface TagResult {
    /**
     * The tag secret was created.
     *
     * @property secret The secret to store on the tag.
     */
    data class Created(val secret: String): TagResult {
        /**
         * Returns a string representation of the result with the secret masked.
         *
         * @return A sanitized string excluding the raw secret value.
         */
        override fun toString(): String = "Created(secret=********)"
    }

    /** The account can't log in with a tag. */
    data object NotAllowed: TagResult

    /** The request failed for any other reason, such as no connection, a missing permission or a server error. */
    data object Failed: TagResult
}
