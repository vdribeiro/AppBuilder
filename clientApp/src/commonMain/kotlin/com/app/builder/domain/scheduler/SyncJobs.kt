package com.app.builder.domain.scheduler

import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.uuid.Uuid
import io.ktor.client.HttpClient
import app.cash.sqldelight.SuspendingTransacter
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.locale.now
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.database.safeTransaction
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.Query
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.getPaginated
import com.app.builder.data.http.plugin.GoneException
import com.app.builder.data.http.post
import com.app.builder.data.serializer.decode
import com.app.builder.data.storage.AppFile
import com.app.builder.data.storage.file.SyncFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult

/**
 * Runs the sync job of a collection.
 * Fetches the pages of [url] changed since the watermark under [lastSyncKey] and saves each page with [savePage].
 * When the server answers with [GoneException], fetches the whole collection instead.
 * Then deletes the stale rows with [deleteStale] and saves the new watermark.
 *
 * @param T The type of the collection items.
 * @receiver The HTTP client used to fetch the pages.
 * @param tag The telemetry tag.
 * @param name The name of the collection in telemetry messages.
 * @param job The sync job.
 * @param database The database the pages are saved to.
 * @param url The URL of the collection.
 * @param lastSyncKey The key of the watermark.
 * @param lastSyncUserUuid The user whose rows the watermark covers, or `null` when it covers the rows of every user.
 * @param uuidOf Returns the UUID of an item.
 * @param receivedAtOf Returns the server receipt time of an item.
 * @param savePage Saves a page of items, inside a transaction.
 * @param deleteStale Deletes the stale rows, inside a transaction. Receives the UUIDs of every item fetched after a full sync, or `null` after a delta sync.
 * @return The [JobResult] of the sync.
 */
internal suspend inline fun <reified T> HttpClient.syncCollection(
    tag: String,
    name: String,
    job: Job,
    database: SuspendingTransacter,
    url: URL,
    lastSyncKey: SyncFile.Key,
    lastSyncUserUuid: Uuid? = null,
    noinline uuidOf: (T) -> Uuid,
    noinline receivedAtOf: (T) -> Instant?,
    noinline savePage: suspend (List<T>) -> Unit,
    noinline deleteStale: suspend (receivedUuids: Set<Uuid>?) -> Unit
): JobResult {
    val lastSync = AppFile.sync.watermark(key = lastSyncKey, userUuid = lastSyncUserUuid)
    var latestReceivedAt: Instant? = null
    val receivedUuids = mutableSetOf<Uuid>()
    var fullSync = false
    var result: HttpResult<Unit>

    while (true) {
        result = getPaginated<T>(
            request = HttpRequest(
                url = url,
                headerMap = job.toHeaderMap(),
                queryMap = buildMap { if (!fullSync && !lastSync.isNullOrBlank()) put(key = Query.LastSyncUtc, value = lastSync) }
            ),
            pageSize = ServerConfigs.value.pageSize,
            cursorOf = { receivedAtOf(it).toString() to uuidOf(it).toString() }
        ) { items ->
            latestReceivedAt = AppFile.sync.latestReceivedAt(latest = latestReceivedAt, items = items, receivedAt = receivedAtOf)
            receivedUuids += items.map(transform = uuidOf)
            database.safeTransaction { savePage(items) }
                .fold(onSuccess = { HttpResult.Success(data = Unit) }, onFailure = { HttpResult.Error(error = it) })
        }
        if (fullSync || (result as? HttpResult.Error)?.error !is GoneException) break
        Telemetry.info(tag = tag, message = "Watermark older than the tombstone retention, running a full sync of $name")
        fullSync = true
    }

    return when (result) {
        is HttpResult.Error -> {
            Telemetry.error(tag = tag, message = "Unable to sync $name", throwable = result.error)
            result.error.toJobResult()
        }

        is HttpResult.Success -> {
            database.safeTransaction { deleteStale(receivedUuids.takeIf { fullSync }) }.onFailure {
                Telemetry.error(tag = tag, message = "Unable to delete stale $name", throwable = it)
                return it.toJobResult()
            }
            AppFile.sync.saveWatermark(key = lastSyncKey, userUuid = lastSyncUserUuid, latestReceivedAt = latestReceivedAt)
            Telemetry.info(tag = tag, message = "Successfully fetched $name")
            JobResult.Success
        }
    }
}

/**
 * Saves the items of a page that have no local row, or that are not older than it by `modifiedAt`.
 * The local rows are looked up in chunks of [ClientConfigs] `batchSize`.
 *
 * @param T The type of the items.
 * @param items The items of the page.
 * @param uuidOf Returns the UUID of an item.
 * @param modifiedAtOf Returns the time an item was last updated.
 * @param getLocal Returns the UUID and `modifiedAt` of the local rows with the given UUIDs.
 * @param upsert Saves an item.
 */
internal suspend fun <T> mergePage(
    items: List<T>,
    uuidOf: (T) -> Uuid,
    modifiedAtOf: (T) -> Instant,
    getLocal: suspend (uuids: List<Uuid>) -> List<Pair<Uuid, Instant>>,
    upsert: suspend (T) -> Unit
) {
    val local = items.map(transform = uuidOf).chunked(size = ClientConfigs.value.batchSize).flatMap { getLocal(it) }.toMap()
    items.forEach { item ->
        val localModifiedAt = local[uuidOf(item)]
        if (localModifiedAt == null || modifiedAtOf(item) >= localModifiedAt) upsert(item)
    }
}

/**
 * Deletes the local rows deleted longer than [ServerConfigs] `tombstoneRetention` ago and, after a full sync, the rows it didn't receive.
 * The rows with a pending or running job are kept.
 *
 * @receiver The scheduler holding the jobs.
 * @param entityType The entity type of the rows.
 * @param receivedUuids The UUIDs of the rows a full sync received, or `null` after a delta sync.
 * @param getDeleted Returns the UUID and `deletedAt` of the deleted local rows.
 * @param getUuids Returns the UUIDs of the local rows a full sync replaces.
 * @param delete Deletes the local rows with the given UUIDs.
 */
internal suspend fun Scheduler.deleteStaleRows(
    entityType: EntityType,
    receivedUuids: Set<Uuid>?,
    getDeleted: suspend () -> List<Pair<Uuid, Instant>>,
    getUuids: suspend () -> List<Uuid>,
    delete: suspend (uuids: List<Uuid>) -> Unit
) {
    val before = now() - ServerConfigs.value.tombstoneRetention.milliseconds
    val purged = getDeleted().filter { [_, deletedAt] -> deletedAt < before }.map { [uuid, _] -> uuid }
    val unreceived = receivedUuids?.let { received -> getUuids().filterNot { it in received } }.orEmpty()
    val active = getActiveEntityUuids(entityType = entityType)
    ((purged + unreceived).toSet() - active).chunked(size = ClientConfigs.value.batchSize).forEach { delete(it) }
}

/**
 * Runs the sync job of one item: fetches the item of [url] with the UUID of the [job] and saves it with [save].
 *
 * @param T The type of the item.
 * @receiver The HTTP client used to fetch the item.
 * @param tag The telemetry tag.
 * @param name The name of the item in telemetry messages.
 * @param job The sync job.
 * @param database The database the item is saved to.
 * @param url The URL of the collection the item belongs to.
 * @param save Saves the item, inside a transaction.
 * @return The [JobResult] of the sync.
 */
internal suspend inline fun <reified T> HttpClient.syncItem(
    tag: String,
    name: String,
    job: Job,
    database: SuspendingTransacter,
    url: URL,
    noinline save: suspend (T) -> Unit
): JobResult {
    val entityUuid = job.entityUuid ?: return Throwable(message = "Missing entity uuid").toJobResult()

    return when (val result = get<T>(request = HttpRequest(url = url, headerMap = job.toHeaderMap()), uuid = entityUuid)) {
        is HttpResult.Error -> {
            Telemetry.error(tag = tag, message = "Unable to get remote $name $entityUuid", throwable = result.error)
            result.error.toJobResult()
        }

        is HttpResult.Success -> database.safeTransaction { save(result.data) }.fold(
            onSuccess = {
                Telemetry.info(tag = tag, message = "Successfully fetched $name $entityUuid")
                JobResult.Success
            },
            onFailure = {
                Telemetry.error(tag = tag, message = "Unable to sync $name $entityUuid", throwable = it)
                it.toJobResult()
            }
        )
    }
}

/**
 * Runs the upsert job of one item: decodes the item from the payload of the [job], posts it to [url] and saves the answer with [save].
 *
 * @param T The type of the item.
 * @receiver The HTTP client used to post the item.
 * @param tag The telemetry tag.
 * @param name The name of the item in telemetry messages.
 * @param job The upsert job.
 * @param database The database the answer is saved to.
 * @param url The URL of the collection the item belongs to.
 * @param validate Returns why the decoded item may not be posted, or `null` when it may.
 * @param send Posts the item, or `null` to post it as JSON.
 * @param save Saves the answer, inside a transaction.
 * @return The [JobResult] of the upsert.
 */
internal suspend inline fun <reified T> HttpClient.postItem(
    tag: String,
    name: String,
    job: Job,
    database: SuspendingTransacter,
    url: URL,
    noinline validate: (T) -> Throwable? = { null },
    noinline send: (suspend (HttpRequest, T) -> HttpResult<T>)? = null,
    noinline save: suspend (T) -> Unit
): JobResult {
    val item = job.payload?.let { decode<T>(value = it) } ?: run {
        val throwable = Throwable(message = "Unable to decode $name")
        Telemetry.error(tag = tag, message = "Invalid $name payload", throwable = throwable)
        return throwable.toJobResult()
    }
    validate(item)?.let { return it.toJobResult() }

    val request = HttpRequest(url = url, headerMap = job.toHeaderMap())
    return when (val result = send?.invoke(request, item) ?: post<T, T>(request = request, body = item)) {
        is HttpResult.Error -> {
            Telemetry.error(tag = tag, message = "Unable to post $name", throwable = result.error)
            result.error.toJobResult()
        }

        is HttpResult.Success -> database.safeTransaction { save(result.data) }.fold(
            onSuccess = {
                Telemetry.info(tag = tag, message = "Successfully upserted $name")
                JobResult.Success
            },
            onFailure = {
                Telemetry.error(tag = tag, message = "Unable to sync $name", throwable = it)
                it.toJobResult()
            }
        )
    }
}

/**
 * Queues a job fetching the rows of [entityType], or only the row with [entityUuid].
 *
 * @receiver The scheduler the job is queued on.
 * @param userUuid The UUID of the user the job runs for.
 * @param entityType The entity type of the rows.
 * @param entityUuid The UUID of the row to fetch, or `null` to fetch every row changed since the last sync.
 */
internal suspend fun Scheduler.queueGet(userUuid: Uuid, entityType: EntityType, entityUuid: Uuid? = null) =
    queue(job = Job(userUuid = userUuid, entityUuid = entityUuid, entityType = entityType, type = Job.Type.GET))
