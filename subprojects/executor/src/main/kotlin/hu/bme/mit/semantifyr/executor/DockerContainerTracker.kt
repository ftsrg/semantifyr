/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

import com.github.dockerjava.api.DockerClient
import com.github.dockerjava.api.command.CreateContainerResponse
import com.github.dockerjava.api.exception.ConflictException
import com.github.dockerjava.api.exception.NotFoundException
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.logging.warn
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.locks.ReentrantReadWriteLock
import kotlin.concurrent.read

object DockerContainerTracker {

    private val logger by loggerFactory()
    private val containers = ConcurrentHashMap<DockerClient, MutableSet<String>>()
    private val creation = ReentrantReadWriteLock()

    init {
        Runtime.getRuntime().addShutdownHook(
            Thread({ killAll() }, "semantifyr-docker-killer"),
        )
    }

    fun create(
        client: DockerClient,
        create: () -> CreateContainerResponse,
    ): CreateContainerResponse {
        return creation.read {
            create().also {
                containers.computeIfAbsent(client) {
                    ConcurrentHashMap.newKeySet()
                }.add(it.id)
            }
        }
    }

    fun untrack(
        client: DockerClient,
        containerId: String,
    ) {
        containers[client]?.remove(containerId)
    }

    private fun killAll() {
        // never released, so that nothing is created until the program has ended
        creation.writeLock().lock()
        val snapshot = containers.mapValues {
            it.value.toList()
        }
        val total = snapshot.values.sumOf { it.size }
        if (total == 0) {
            return
        }

        logger.info { "Shutdown: killing and removing $total still-running container(s)" }

        for ((client, ids) in snapshot) {
            for (id in ids) {
                try {
                    client.killContainerCmd(id).exec()
                } catch (throwable: Throwable) {
                    logger.debug(throwable) { "Kill of Docker container $id failed (likely already exited)." }
                }
                try {
                    client.removeContainerCmd(id).withForce(true).exec()
                } catch (_: NotFoundException) {
                    logger.debug { "Docker container $id is already removed." }
                } catch (_: ConflictException) {
                    logger.debug { "Docker container $id is already being removed." }
                } catch (throwable: Throwable) {
                    logger.warn(throwable) { "Error removing container." }
                }
            }
        }
    }
}
