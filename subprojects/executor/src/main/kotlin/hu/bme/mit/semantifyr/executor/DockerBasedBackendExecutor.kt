/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

import com.github.dockerjava.api.DockerClient
import com.github.dockerjava.api.command.CreateContainerResponse
import com.github.dockerjava.api.exception.NotFoundException
import com.github.dockerjava.api.model.WaitResponse
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import org.apache.commons.io.output.NullOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream

abstract class DockerBasedBackendExecutor(
    protected val image: String,
    private val daemon: DockerDaemon = DockerDaemon.Process,
) : BackendExecutor {

    protected val logger by loggerFactory()

    protected val dockerClient: DockerClient
        get() = daemon.client

    override fun checkAvailability(): AvailabilityReport {
        return daemon.availability
    }

    override fun prepare() {
        try {
            dockerClient.inspectImageCmd(image).exec()
            logger.debug { "Docker image $image already present locally" }
        } catch (_: NotFoundException) {
            val (repository, tag) = splitImageReference(image)
            logger.info { "Pulling Docker image $repository:$tag (not present locally)" }
            dockerClient.pullImageCmd(repository)
                .withTag(tag)
                .start()
                .awaitCompletion()
            logger.info { "Pulled Docker image $repository:$tag" }
        }
    }

    protected suspend fun runContainer(
        logFile: File? = null,
        errorFile: File? = null,
        create: () -> CreateContainerResponse,
    ): WaitResponse {
        prepareOutputFiles(logFile, errorFile)
        return runTool {
            val container = DockerContainerTracker.create(dockerClient, create)
            try {
                val response = startAndWait(container)
                saveContainerLogs(container, logFile, errorFile)
                response
            } catch (cancellation: CancellationException) {
                withContext(NonCancellable) {
                    killContainer(container)
                    if (cancellation !is AbandonedException) {
                        saveContainerLogs(container, logFile, errorFile)
                    }
                }
                throw cancellation
            } finally {
                destroyContainer(container)
            }
        }
    }

    private suspend fun startAndWait(container: CreateContainerResponse): WaitResponse {
        currentCoroutineContext().ensureActive()
        dockerClient.startContainerCmd(container.id).exec()
        return runAsync(Dispatchers.IO) {
            dockerClient.waitContainerCmd(container.id).exec(it)
        }
    }

    private fun killContainer(container: CreateContainerResponse) {
        try {
            dockerClient.killContainerCmd(container.id).exec()
            logger.debug { "Killed Docker container ${container.id}" }
        } catch (throwable: Throwable) {
            logger.debug(throwable) { "Kill of Docker container ${container.id} failed (likely already exited)." }
        }
    }

    private fun destroyContainer(container: CreateContainerResponse) {
        try {
            dockerClient.removeContainerCmd(container.id).withForce(true).exec()
            DockerContainerTracker.untrack(dockerClient, container.id)
        } catch (throwable: Throwable) {
            logger.debug(throwable) { "Best-effort remove of Docker container ${container.id} failed." }
        }
    }

    private suspend fun saveContainerLogs(
        container: CreateContainerResponse,
        logFile: File?,
        errorFile: File?,
    ) {
        try {
            StreamLoggerCallback(appendingStream(logFile), appendingStream(errorFile)).use {
                dockerClient.logContainerCmd(container.id)
                    .withStdOut(true)
                    .withStdErr(true)
                    .withTailAll()
                    .exec(it)
                    .await()
            }
        } catch (cancellation: CancellationException) {
            throw cancellation
        } catch (throwable: Throwable) {
            logger.debug(throwable) { "Failed to stream logs for Docker container ${container.id}." }
        }
    }

    private fun appendingStream(file: File?): OutputStream {
        return file?.let {
            FileOutputStream(it, true)
        } ?: NullOutputStream.INSTANCE
    }

    private fun splitImageReference(reference: String): ImageReference {
        if (reference.contains('@')) {
            return ImageReference(reference, "latest")
        }
        val colonIndex = reference.lastIndexOf(':')
        if (colonIndex >= 0 && !reference.substring(colonIndex + 1).contains('/')) {
            return ImageReference(reference.substring(0, colonIndex), reference.substring(colonIndex + 1))
        }
        return ImageReference(reference, "latest")
    }

    private data class ImageReference(
        val repository: String,
        val tag: String,
    )
}
