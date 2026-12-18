package com.app.builder.domain.usecase.seed

import com.app.builder.domain.usecase.Outcome

/** Seed use cases. */
interface SeedUseCases {

    /**
     * Seeds the admin account of the environment and the translations file, and in development mode the seed file too.
     * Each one is seeded even when another fails.
     *
     * @return [Outcome.Success] when all were seeded, or [Outcome.Error] when any failed.
     * @throws IllegalStateException If the admin UUID, username or password is missing from the environment.
     */
    suspend fun seed(): Outcome<Unit>
}
