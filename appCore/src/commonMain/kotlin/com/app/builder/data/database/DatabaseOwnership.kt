package com.app.builder.data.database

import kotlinx.coroutines.flow.StateFlow

/** Ownership of the local database by this running instance of the app. One instance owns it at a time. */
expect object DatabaseOwnership {

    /** Whether this instance owns the database, or `null` while that is not known yet. */
    val owned: StateFlow<Boolean?>

    /** Takes the database from the instance that owns it. */
    fun take()
}
