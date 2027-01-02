package com.app.builder.domain.gateway.file

import kotlin.uuid.Uuid
import com.app.builder.domain.file.FileMetadata
import com.app.builder.domain.scheduler.Job
import com.app.builder.domain.scheduler.JobResult

/** Defines the repository for files. */
interface FileRepository {

    /** Enqueues files synchronization. */
    suspend fun syncFiles()

    /**
     * Enqueues a file synchronization.
     *
     * @param uuid The unique identifier of the file to sync.
     */
    suspend fun syncFile(uuid: Uuid)

    /**
     * Attempts to fetch the latest files from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncFiles(job: Job): JobResult

    /**
     * Attempts to fetch a file from the remote server.
     *
     * @param job The job configuration blueprint.
     * @return The [JobResult].
     */
    suspend fun executeSyncFile(job: Job): JobResult

    /**
     * Inserts a new file or updates an existing one.
     *
     * @param file The [FileMetadata] to be inserted or updated.
     */
    suspend fun upsertFile(file: FileMetadata)

    /**
     * Executes the background job to upsert a file, handling synchronization with the remote server.
     * The content goes along while the device holds the copy kept for the upload, which is deleted once the server has it.
     *
     * @param job The persistent background [Job] responsible for the upsert execution.
     * @return The [JobResult].
     */
    suspend fun executeUpsertFile(job: Job): JobResult
}
