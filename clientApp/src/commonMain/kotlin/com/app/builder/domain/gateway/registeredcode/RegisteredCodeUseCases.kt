package com.app.builder.domain.gateway.registeredcode

import kotlinx.coroutines.flow.Flow
import com.app.builder.domain.registeredcode.RegisteredCode

/** Defines the business workflows for registered codes. */
interface RegisteredCodeUseCases {

    /** Enqueues registered codes synchronization. */
    suspend fun syncRegisteredCodes()

    /**
     * Observes the registered code of a physical code.
     *
     * @param type The kind of code.
     * @param identifier What tells the code apart from every other code of its [type].
     * @return [Flow] emitting the [RegisteredCode] of the code, or null while it is not registered.
     */
    fun observeRegisteredCode(type: RegisteredCode.Type, identifier: String): Flow<RegisteredCode?>

    /**
     * Registers a physical code, replacing every other registered code of the same [RegisteredCode.type] and [RegisteredCode.identifier].
     *
     * @param registeredCode The [RegisteredCode] to register.
     */
    suspend fun registerCode(registeredCode: RegisteredCode)

    /**
     * Removes the registration of a physical code.
     *
     * @param type The kind of code.
     * @param identifier What tells the code apart from every other code of its [type].
     */
    suspend fun unregisterCode(type: RegisteredCode.Type, identifier: String)
}
