package com.app.builder.data.http

import com.app.builder.core.coroutine.StateHolder

/**
 * The update the server asks for after refusing this app version.
 *
 * @property link The address the app is updated from, or `null` when the server gave none.
 */
data class RequiredUpdate(val link: String?) {
    /** Holds the required update, or `null` while the server hasn't refused this app version. */
    companion object: StateHolder<RequiredUpdate?>(initialValue = null)
}
