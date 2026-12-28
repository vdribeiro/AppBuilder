package com.app.builder.domain.gateway.push

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import com.app.builder.Dependency
import com.app.builder.core.coroutine.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.post
import com.app.builder.data.serializer.encode
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.notification.NotificationPreference
import com.app.builder.domain.push.PushPayload
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.postItem
import com.app.builder.domain.scheduler.queueGet
import com.app.builder.domain.scheduler.toHeaderMap
import database.AppDatabase

/**
 * Gateway implementation to send push notifications and to keep the notification preferences of the current user.
 * The guest has no notification preferences.
 *
 * @property currentAccount The account of the current user.
 * @property database The SQLite database instance, holding the transaction of a posted preference.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class PushGateway(
    private val currentAccount: StateFlow<Account>,
    private val database: AppDatabase,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): PushUseCases, PushRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    /** Whether the current user is the guest. */
    private val guest: Boolean get() = account.userUuid == Dependency.guestAccount.userUuid

    override suspend fun push(pushPayload: PushPayload): Boolean = withContext(context = Dispatcher.IO) {
        when {
            pushPayload.userUuid == null -> send(url = URL.Broadcast, pushPayload = pushPayload)
            else -> send(url = URL.Push, pushPayload = pushPayload)
        }
    }

    override fun observeNotificationPreferences(): Flow<List<NotificationPreference>> = flow {
        emitAll(AppFile.notificationPreferences.observe(userUuid = account.userUuid))
    }
        .flowOn(context = Dispatcher.IO)
        .catch {
            Telemetry.error(tag = TAG, message = "Unable to observe notification preferences", throwable = it)
            emit(value = emptyList())
        }

    override suspend fun setNotificationPreference(entityType: EntityType, shown: Boolean) = withContext(context = Dispatcher.IO) {
        if (guest) return@withContext

        val preference = NotificationPreference(entityType = entityType, shown = shown)
        if (!AppFile.notificationPreferences.merge(userUuid = account.userUuid, preferences = listOf(preference))) {
            Telemetry.error(tag = TAG, message = "Unable to save the $entityType notification preference")
        }
        val job = Job(
            userUuid = account.userUuid,
            entityUuid = account.userUuid,
            entityType = EntityType.NOTIFICATION,
            type = Job.Type.POST,
            payload = encode(value = preference)
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncNotificationPreferences() = withContext(context = Dispatcher.IO) {
        if (guest) return@withContext

        scheduler.queueGet(userUuid = account.userUuid, entityType = EntityType.NOTIFICATION)
    }

    override suspend fun executeSyncNotificationPreferences(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        when (val result = httpClient.get<List<NotificationPreference>>(request = HttpRequest(url = URL.NotificationPreferences, headerMap = job.toHeaderMap()))) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to get notification preferences", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                AppFile.notificationPreferences.merge(userUuid = job.userUuid, preferences = result.data)
                Telemetry.info(tag = TAG, message = "Successfully fetched notification preferences")
                JobResult.Success
            }
        }
    }

    override suspend fun executeUpsertNotificationPreference(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        httpClient.postItem<NotificationPreference>(
            tag = TAG,
            name = "notification preference",
            job = job,
            database = database,
            url = URL.NotificationPreferences,
            save = { AppFile.notificationPreferences.merge(userUuid = job.userUuid, preferences = listOf(it)) }
        )
    }

    /**
     * Posts a push notification [pushPayload] to the given [url].
     *
     * @param url The endpoint to send the push notification to.
     * @param pushPayload The push notification payload to send.
     * @return `true` if the request succeeded; `false` otherwise.
     */
    private suspend fun send(url: URL, pushPayload: PushPayload): Boolean =
        when (val result = httpClient.post<PushPayload, String>(request = HttpRequest(url = url), body = pushPayload)) {
            is HttpResult.Success -> true
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to send to ${url.path}", throwable = result.error)
                false
            }
        }

    companion object {
        private const val TAG = "PushGateway"
    }
}
