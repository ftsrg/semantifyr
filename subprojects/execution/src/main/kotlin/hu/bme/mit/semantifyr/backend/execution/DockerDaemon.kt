/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend.execution

import com.github.dockerjava.api.DockerClient
import com.github.dockerjava.api.exception.DockerClientException
import com.github.dockerjava.core.DefaultDockerClientConfig
import com.github.dockerjava.core.DockerClientImpl
import com.github.dockerjava.httpclient5.ApacheDockerHttpClient
import hu.bme.mit.semantifyr.logging.debug
import hu.bme.mit.semantifyr.logging.loggerFactory
import java.time.Duration

class DockerDaemon(
    clientFactory: () -> DockerClient,
    private val availabilityProbe: (DockerClient) -> AvailabilityReport,
) {

    val client: DockerClient by lazy {
        clientFactory()
    }

    val availability: AvailabilityReport by lazy {
        val constructed = try {
            client
        } catch (exception: DockerClientException) {
            return@lazy invalidConfiguration(exception)
        } catch (exception: IllegalArgumentException) {
            return@lazy invalidConfiguration(exception)
        }
        availabilityProbe(constructed)
    }

    private fun invalidConfiguration(exception: RuntimeException): AvailabilityReport {
        logger.debug(exception) { "Docker client cannot be constructed." }
        return AvailabilityReport.Unavailable("the Docker configuration is invalid: ${exception.message}")
    }

    companion object {
        private val logger by loggerFactory()

        val Process = DockerDaemon(
            clientFactory = ::createClient,
            availabilityProbe = ::linuxContainerAvailability,
        )

        private fun createClient(): DockerClient {
            val config = DefaultDockerClientConfig.createDefaultConfigBuilder().build()
            val httpClient = ApacheDockerHttpClient.Builder()
                .dockerHost(config.dockerHost)
                .sslConfig(config.sslConfig)
                // the default of three minutes is spent spinning on a Windows host whose Docker is not running
                .connectionTimeout(Duration.ofSeconds(10))
                .build()
            return DockerClientImpl.getInstance(config, httpClient)
        }

        internal fun linuxContainerAvailability(client: DockerClient): AvailabilityReport {
            val osType = try {
                client.infoCmd().exec().osType
            } catch (throwable: Throwable) {
                logger.debug(throwable) { "Docker daemon is unreachable." }
                return AvailabilityReport.Unavailable("no Docker daemon is reachable")
            }

            if (osType != "linux") {
                return AvailabilityReport.Unavailable("the Docker daemon runs $osType containers, the backend images need linux")
            }

            logger.debug { "Docker daemon reachable" }
            return AvailabilityReport.Available
        }
    }
}
