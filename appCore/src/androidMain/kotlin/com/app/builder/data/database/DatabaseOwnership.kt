package com.app.builder.data.database

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** The app runs as a single instance, which always owns the database. */
actual object DatabaseOwnership {

    actual val owned: StateFlow<Boolean?> = MutableStateFlow<Boolean?>(value = true).asStateFlow()

    actual fun take() = Unit
}
