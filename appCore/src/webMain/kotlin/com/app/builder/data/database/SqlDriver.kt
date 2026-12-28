package com.app.builder.data.database

import kotlinx.coroutines.withContext
import org.w3c.dom.Worker
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import app.cash.sqldelight.driver.worker.WebWorkerDriver
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.test.ExcludeFromTesting

@ExcludeFromTesting
actual suspend fun createSqlDriver(
    name: String,
    schema: SqlSchema<QueryResult.AsyncValue<Unit>>
): SqlDriver = withContext(context = Dispatcher.IO) {
    persistStorage()
    WebWorkerDriver(worker = getWorker(name = name)).also { driver ->
        runSuspendCatching {
            schema.create(driver = driver).await()
        }.onFailure {
            Telemetry.error(tag = TAG, message = "Unable to create database schema", throwable = it)
        }
    }
}

/** Asks the browser to keep this origin's storage, the database included, when it runs low on space, unless it already does. */
@JsFun(code = """() => { navigator.storage?.persisted?.().then(persisted => persisted || navigator.storage.persist()).catch(() => {}) }""")
private external fun persistStorage()

/**
 * Creates the Web Worker that runs SQLite off the main thread, with the database stored in the Origin Private File System.
 *
 * @param name The name of the database file, given to the worker as its name.
 * @return A new [Worker] running the SQLite worker script.
 */
@JsFun(code = """(name) => new Worker(new URL("appbuilder-sqlite-worker/sqlite.worker.js", import.meta.url), { name: name })""")
private external fun getWorker(name: String): Worker

private const val TAG = "SqlDriver"
