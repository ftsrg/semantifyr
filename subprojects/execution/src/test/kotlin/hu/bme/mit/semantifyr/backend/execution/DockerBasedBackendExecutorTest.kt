/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backend.execution

import com.github.dockerjava.api.DockerClient
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger

class DockerBasedBackendExecutorTest {

    private class TestExecutor(
        image: String,
        daemon: DockerDaemon,
    ) : DockerBasedBackendExecutor(image, daemon)

    @Test
    fun `executors of one daemon report its probe, which runs once`() {
        val probes = AtomicInteger()
        val report = AvailabilityReport.Unavailable("unreachable")
        val daemon = DockerDaemon(
            clientFactory = {
                Proxy.newProxyInstance(DockerClient::class.java.classLoader, arrayOf(DockerClient::class.java)) { _, method, _ ->
                    error("unexpected call to ${method.name}")
                } as DockerClient
            },
            availabilityProbe = {
                probes.incrementAndGet()
                report
            },
        )
        val executors = listOf(
            TestExecutor("first:1", daemon),
            TestExecutor("second:1", daemon),
        )

        repeat(2) {
            executors.forEach {
                assertThat(it.availability()).isSameAs(report)
            }
        }

        assertThat(probes.get()).isEqualTo(1)
    }
}
