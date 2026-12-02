/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend.execution

import com.github.dockerjava.api.DockerClient
import com.github.dockerjava.api.command.InfoCmd
import com.github.dockerjava.api.model.Info
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy

class DockerDaemonTest {

    private inline fun <reified T> fake(crossinline answer: (String) -> Any?): T {
        return Proxy.newProxyInstance(T::class.java.classLoader, arrayOf(T::class.java)) { _, method, _ ->
            answer(method.name)
        } as T
    }

    private fun answering(info: () -> Info): DockerClient {
        val infoCommand = fake<InfoCmd> {
            check(it == "exec") {
                "unexpected call to $it"
            }
            info()
        }
        return fake<DockerClient> {
            check(it == "infoCmd") {
                "unexpected call to $it"
            }
            infoCommand
        }
    }

    @Test
    fun `a daemon serving linux containers is available`() {
        val client = answering {
            Info().withOsType("linux")
        }

        assertThat(DockerDaemon.linuxContainerAvailability(client)).isEqualTo(AvailabilityReport.Available)
    }

    @Test
    fun `a daemon serving windows containers is unavailable for its container type`() {
        val client = answering {
            Info().withOsType("windows")
        }

        assertThat(DockerDaemon.linuxContainerAvailability(client)).isEqualTo(AvailabilityReport.Unavailable("the Docker daemon runs windows containers, the backend images need linux"))
    }

    @Test
    fun `a daemon that does not answer is unavailable for being unreachable`() {
        val client = answering {
            throw RuntimeException("connection refused")
        }

        assertThat(DockerDaemon.linuxContainerAvailability(client)).isEqualTo(AvailabilityReport.Unavailable("no Docker daemon is reachable"))
    }
}
