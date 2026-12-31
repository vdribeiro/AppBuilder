package com.app.builder.data.database

import kotlinx.coroutines.withContext
import app.cash.sqldelight.Query
import app.cash.sqldelight.async.coroutines.awaitAsOne
import app.cash.sqldelight.db.QueryResult
import app.cash.sqldelight.db.SqlCursor
import app.cash.sqldelight.db.SqlDriver
import app.cash.sqldelight.db.SqlPreparedStatement
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.coroutine.runSuspendCatching
import com.app.builder.core.telemetry.Telemetry
import database.Account
import database.AppDatabase
import database.Building
import database.BuildingEquipment
import database.BuildingMaterial
import database.BuildingUser
import database.DeviceLocation
import database.Equipment
import database.EquipmentUser
import database.FileMetadata
import database.Job
import database.Material
import database.RegisteredCode
import database.Registry
import database.Role
import database.Session
import database.Task
import database.TimePunch
import database.Translation
import database.User

// Aliases mapping generated database schema models to more convenient names.
typealias JobSchema = Job
typealias RegistrySchema = Registry
typealias TranslationSchema = Translation
typealias SessionSchema = Session
typealias AccountSchema = Account
typealias UserSchema = User
typealias RoleSchema = Role
typealias DeviceLocationSchema = DeviceLocation
typealias RegisteredCodeSchema = RegisteredCode
typealias TaskSchema = Task
typealias FileMetadataSchema = FileMetadata
typealias TimePunchSchema = TimePunch
typealias EquipmentSchema = Equipment
typealias BuildingSchema = Building
typealias BuildingEquipmentSchema = BuildingEquipment
typealias MaterialSchema = Material
typealias BuildingMaterialSchema = BuildingMaterial
typealias BuildingUserSchema = BuildingUser
typealias EquipmentUserSchema = EquipmentUser

/**
 * Drops every table in the database and creates them again from [AppDatabase.Schema], so a database left with an older schema is rebuilt too.
 * The database is then marked with the fingerprint of [AppDatabase.Schema].
 * Observers of the dropped tables are notified, so their queries run again against the new tables.
 * Executes within an IO dispatcher and captures failures gracefully.
 */
suspend fun SqlDriver.reset() = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        val tables = getTableNames()
        tables.forEach { execute(identifier = null, sql = "DROP TABLE IF EXISTS \"$it\"", parameters = 0).await() }
        AppDatabase.Schema.create(driver = this@reset).await()
        execute(identifier = null, sql = "$FINGERPRINT_PRAGMA = ${schemaFingerprint()}", parameters = 0).await()
        notifyListeners(queryKeys = tables.toTypedArray())
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to recreate database", throwable = it)
    }.getOrDefault(defaultValue = Unit)
}

/**
 * Recreates the database with [reset] when it is not marked with the fingerprint of [AppDatabase.Schema], as a database created from another version of the schema is.
 * The changes it holds that were not sent to the server yet are lost, and their number is reported as an error.
 * A database whose mark cannot be read is left as it is.
 *
 * @return `true` if the database was recreated.
 */
suspend fun SqlDriver.resetIfOutdated(): Boolean = withContext(context = Dispatcher.IO) {
    runSuspendCatching {
        val outdated = getFingerprint() != schemaFingerprint().toLong()
        if (outdated) {
            val unsentChanges = runSuspendCatching { queryLong(sql = UNSENT_CHANGES_QUERY) }.getOrDefault(defaultValue = 0L)
            if (unsentChanges > 0L) Telemetry.error(tag = TAG, message = "Recreating the database loses $unsentChanges changes that were not sent to the server")
            reset()
        }
        outdated
    }.onFailure {
        Telemetry.error(tag = TAG, message = "Unable to check the database schema", throwable = it)
    }.getOrDefault(defaultValue = false)
}

/**
 * Reads the fingerprint the database is marked with.
 *
 * @return The fingerprint, or `0` for a database that was never marked.
 */
private suspend fun SqlDriver.getFingerprint(): Long = queryLong(sql = FINGERPRINT_PRAGMA)

/**
 * Computes the fingerprint of [AppDatabase.Schema] from the statements that create it.
 *
 * @return The fingerprint, never `0`.
 */
private suspend fun schemaFingerprint(): Int {
    val statements = mutableListOf<String>()
    val recorder = object: SqlDriver by NoOpSqlDriver {
        override fun execute(identifier: Int?, sql: String, parameters: Int, binders: (SqlPreparedStatement.() -> Unit)?): QueryResult<Long> {
            statements += sql
            return QueryResult.Value(value = 0L)
        }
    }
    AppDatabase.Schema.create(driver = recorder).await()
    val fingerprint = statements.joinToString(separator = "\n").fold(initial = 0) { hash, char -> 31 * hash + char.code }
    return if (fingerprint == 0) 1 else fingerprint
}

/**
 * Runs a query that answers one number.
 *
 * @param sql The query to run.
 * @return The number in the first column of the first row, or `0` when it is null.
 */
private suspend fun SqlDriver.queryLong(sql: String): Long = object: Query<Long>(mapper = { it.getLong(index = 0) ?: 0L }) {
    override fun <R> execute(mapper: (SqlCursor) -> QueryResult<R>): QueryResult<R> = executeQuery(
        identifier = null,
        sql = sql,
        mapper = mapper,
        parameters = 0
    )

    override fun addListener(listener: Listener) = Unit
    override fun removeListener(listener: Listener) = Unit
}.awaitAsOne()

/** The SQLite setting the database is marked with the fingerprint of its schema in. */
private const val FINGERPRINT_PRAGMA = "PRAGMA application_id"

/** Counts the jobs that change the server and did not complete. */
private const val UNSENT_CHANGES_QUERY = "SELECT COUNT(*) FROM Job WHERE type != 'GET' AND state IN ('PENDING', 'RUNNING', 'FAILED')"

private const val TAG = "Database"
