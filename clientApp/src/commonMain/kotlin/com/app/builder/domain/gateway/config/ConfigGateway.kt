package com.app.builder.domain.gateway.config

import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import io.ktor.client.HttpClient
import com.app.builder.core.config.ClientConfigs
import com.app.builder.core.config.ClientFlags
import com.app.builder.core.config.ServerConfigs
import com.app.builder.core.config.ServerFlags
import com.app.builder.core.flow.Dispatcher
import com.app.builder.core.telemetry.Telemetry
import com.app.builder.data.http.HttpRequest
import com.app.builder.data.http.HttpResult
import com.app.builder.data.http.URL
import com.app.builder.data.http.get
import com.app.builder.data.http.post
import com.app.builder.data.storage.AppFile
import com.app.builder.domain.EntityType
import com.app.builder.domain.account.Account
import com.app.builder.domain.gateway.account.validatePermission
import com.app.builder.domain.permission.PermissionAction
import com.app.builder.domain.permission.PermissionType
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult
import com.app.builder.domain.scheduler.JobResult.NoOp.toJobResult
import com.app.builder.domain.scheduler.Scheduler
import com.app.builder.domain.scheduler.toHeaderMap

/**
 * Gateway implementation for Config Use Cases and Repository.
 *
 * @property currentAccount The account of the current user, holding its latest permissions.
 * @property httpClient The HTTP client used for network operations.
 * @property scheduler The job scheduler for background tasks.
 */
class ConfigGateway(
    private val currentAccount: StateFlow<Account>,
    private val httpClient: HttpClient,
    private val scheduler: Scheduler
): ConfigUseCases, ConfigRepository {

    /** The account of the current user, as it is now. */
    private val account: Account get() = currentAccount.value

    override suspend fun updateFeatureFlags(flags: ClientFlags): ClientFlags? = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.CONFIG, action = PermissionAction.EDIT)?.let { return@withContext null }

        when (val result = httpClient.post<ClientFlags, ClientFlags>(request = HttpRequest(url = URL.ClientFlags), body = flags)) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to update client feature flags", throwable = result.error)
                null
            }

            is HttpResult.Success -> {
                AppFile.clientFlags.save { result.data }
                ClientFlags.set { result.data }
                Telemetry.info(tag = TAG, message = "Successfully updated client feature flags: ${result.data}")
                result.data
            }
        }
    }

    override suspend fun updateConfigs(configs: ClientConfigs): ClientConfigs? = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.CONFIG, action = PermissionAction.EDIT)?.let { return@withContext null }

        when (val result = httpClient.post<ClientConfigs, ClientConfigs>(request = HttpRequest(url = URL.ClientConfigs), body = configs)) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to update client configs", throwable = result.error)
                null
            }

            is HttpResult.Success -> {
                AppFile.clientConfigs.save { result.data }
                ClientConfigs.set { result.data }
                Telemetry.info(tag = TAG, message = "Successfully updated client configs: ${result.data}")
                result.data
            }
        }
    }

    override suspend fun updateServerFeatureFlags(flags: ServerFlags): ServerFlags? = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.CONFIG, action = PermissionAction.EDIT)?.let { return@withContext null }

        when (val result = httpClient.post<ServerFlags, ServerFlags>(request = HttpRequest(url = URL.ServerFlags), body = flags)) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to update server feature flags", throwable = result.error)
                null
            }

            is HttpResult.Success -> {
                AppFile.serverFlags.save { result.data }
                ServerFlags.set { result.data }
                Telemetry.info(tag = TAG, message = "Successfully updated server feature flags: ${result.data}")
                result.data
            }
        }
    }

    override suspend fun updateServerConfigs(configs: ServerConfigs): ServerConfigs? = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.CONFIG, action = PermissionAction.EDIT)?.let { return@withContext null }

        when (val result = httpClient.post<ServerConfigs, ServerConfigs>(request = HttpRequest(url = URL.ServerConfigs), body = configs)) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to update server configs", throwable = result.error)
                null
            }

            is HttpResult.Success -> {
                AppFile.serverConfigs.save { result.data }
                ServerConfigs.set { result.data }
                Telemetry.info(tag = TAG, message = "Successfully updated server configs: ${result.data}")
                result.data
            }
        }
    }

    override suspend fun load() = withContext(context = Dispatcher.IO) {
        AppFile.clientFlags.cacheFlow.value?.run { ClientFlags.set { this } }
        AppFile.clientConfigs.cacheFlow.value?.run { ClientConfigs.set { this } }
        AppFile.serverFlags.cacheFlow.value?.run { ServerFlags.set { this } }
        AppFile.serverConfigs.cacheFlow.value?.run { ServerConfigs.set { this } }
        Unit
    }

    override suspend fun syncFeatureFlags() = withContext(context = Dispatcher.IO) {
        val job = Job(
            userUuid = account.userUuid,
            entityType = EntityType.CLIENT_FLAG,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncConfigs() = withContext(context = Dispatcher.IO) {
        val job = Job(
            userUuid = account.userUuid,
            entityType = EntityType.CLIENT_CONFIG,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncServerFeatureFlags() = withContext(context = Dispatcher.IO) {
        val job = Job(
            userUuid = account.userUuid,
            entityType = EntityType.SERVER_FLAG,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun syncServerConfigs() = withContext(context = Dispatcher.IO) {
        val job = Job(
            userUuid = account.userUuid,
            entityType = EntityType.SERVER_CONFIG,
            type = Job.Type.GET,
        )
        scheduler.queue(job = job)
    }

    override suspend fun executeSyncFeatureFlags(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.CONFIG, action = PermissionAction.READ)?.let { return@withContext it.toJobResult() }

        when (val result = httpClient.get<ClientFlags>(
            request = HttpRequest(
                url = URL.ClientFlags,
                headerMap = job.toHeaderMap(),
            )
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to get client feature flags", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                AppFile.clientFlags.save { result.data }
                ClientFlags.set { result.data }
                Telemetry.info(tag = TAG, message = "Successfully fetched client feature flags: ${result.data}")
                JobResult.Success
            }
        }
    }

    override suspend fun executeSyncConfigs(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.CONFIG, action = PermissionAction.READ)?.let { return@withContext it.toJobResult() }

        when (val result = httpClient.get<ClientConfigs>(
            request = HttpRequest(
                url = URL.ClientConfigs,
                headerMap = job.toHeaderMap(),
            )
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to get client configs", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                AppFile.clientConfigs.save { result.data }
                ClientConfigs.set { result.data }
                Telemetry.info(tag = TAG, message = "Successfully fetched client configs: ${result.data}")
                JobResult.Success
            }
        }
    }

    override suspend fun executeSyncServerFeatureFlags(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.CONFIG, action = PermissionAction.READ)?.let { return@withContext it.toJobResult() }

        when (val result = httpClient.get<ServerFlags>(
            request = HttpRequest(
                url = URL.ServerFlags,
                headerMap = job.toHeaderMap(),
            )
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to get server feature flags", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                AppFile.serverFlags.save { result.data }
                ServerFlags.set { result.data }
                Telemetry.info(tag = TAG, message = "Successfully fetched server feature flags: ${result.data}")
                JobResult.Success
            }
        }
    }

    override suspend fun executeSyncServerConfigs(job: Job): JobResult = withContext(context = Dispatcher.IO) {
        account.validatePermission(tag = TAG, permissionType = PermissionType.CONFIG, action = PermissionAction.READ)?.let { return@withContext it.toJobResult() }

        when (val result = httpClient.get<ServerConfigs>(
            request = HttpRequest(
                url = URL.ServerConfigs,
                headerMap = job.toHeaderMap(),
            )
        )) {
            is HttpResult.Error -> {
                Telemetry.error(tag = TAG, message = "Unable to get server configs", throwable = result.error)
                result.error.toJobResult()
            }

            is HttpResult.Success -> {
                AppFile.serverConfigs.save { result.data }
                ServerConfigs.set { result.data }
                Telemetry.info(tag = TAG, message = "Successfully fetched server configs: ${result.data}")
                JobResult.Success
            }
        }
    }

    companion object {
        private const val TAG = "ConfigGateway"
    }
}
