package com.app.builder.data.database

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import app.cash.sqldelight.Query
import app.cash.sqldelight.db.AfterVersion
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlSchema
import com.app.builder.core.platform.appDataPath
import com.app.builder.core.security.uuid
import com.app.builder.data.storage.deleteFile
import com.app.builder.test.TestCase

class SqlDriverTest: TestCase() {

    /** A schema creating the single table [TABLE]. */
    private object TestSchema: SqlSchema<QueryResult.AsyncValue<Unit>> {
        override val version: Long = 1

        override fun create(driver: SqlDriver): QueryResult.AsyncValue<Unit> = QueryResult.AsyncValue {
            driver.execute(identifier = null, sql = "CREATE TABLE $TABLE (id INTEGER PRIMARY KEY)", parameters = 0).await()
        }

        override fun migrate(driver: SqlDriver, oldVersion: Long, newVersion: Long, vararg callbacks: AfterVersion): QueryResult.AsyncValue<Unit> =
            QueryResult.AsyncValue {}
    }

    /** A [Query.Listener] fixture that counts its notifications. */
    private class CountingListener: Query.Listener {
        /** The number of notifications received. */
        var notifications = 0

        override fun queryResultsChanged() {
            notifications++
        }
    }

    /** Verifies that [getTableNames] lists the table created by the schema of a [createSqlDriver] database, without the internal SQLite tables. */
    @Test
    fun getTableNamesListsTheSchemaTables() = withDriver { driver ->
        val names = driver.getTableNames()

        assertTrue(actual = TABLE in names)
        assertTrue(actual = names.none { it.startsWith(prefix = "sqlite_") })
    }

    /** Verifies that a [createSqlDriver] driver notifies the listeners of a query key until they are removed, and ignores other keys. */
    @Test
    fun notifiesListenersOfTheirQueryKeysUntilRemoved() = withDriver { driver ->
        val listener = CountingListener()

        driver.addListener(TABLE, listener = listener)
        driver.notifyListeners(TABLE)
        driver.notifyListeners("other")
        assertEquals(expected = 1, actual = listener.notifications)

        driver.removeListener(TABLE, listener = listener)
        driver.notifyListeners(TABLE)
        assertEquals(expected = 1, actual = listener.notifications)
    }

    /**
     * Runs [block] against a new [createSqlDriver] database built from [TestSchema], then closes and deletes it.
     *
     * @param block The test body, given the driver.
     */
    private fun withDriver(block: suspend (SqlDriver) -> Unit) = runUnitTest {
        val name = "${uuid()}.db"
        val driver = createSqlDriver(name = name, schema = TestSchema)
        try {
            block(driver)
        } finally {
            driver.close()
            listOf("", "-wal", "-shm").forEach { deleteFile(path = "$appDataPath/$name$it") }
        }
    }

    private companion object {
        /** The name of the table created by [TestSchema]. */
        private const val TABLE = "item"
    }
}
