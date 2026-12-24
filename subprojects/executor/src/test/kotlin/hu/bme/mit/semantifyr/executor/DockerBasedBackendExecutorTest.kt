/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

import com.github.dockerjava.api.DockerClient
import com.github.dockerjava.api.command.CreateContainerResponse
import com.github.dockerjava.api.command.LogContainerCmd
import com.github.dockerjava.api.command.RemoveContainerCmd
import com.github.dockerjava.api.command.StartContainerCmd
import com.github.dockerjava.api.command.StopContainerCmd
import com.github.dockerjava.api.command.WaitContainerCmd
import com.github.dockerjava.api.model.WaitResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.mockito.Mockito.RETURNS_SELF
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger

class DockerBasedBackendExecutorTest {

    private class TestExecutor(
        image: String,
        daemon: DockerDaemon,
    ) : DockerBasedBackendExecutor(image, daemon) {

        suspend fun run(container: CreateContainerResponse): WaitResponse {
            return runContainer(container)
        }
    }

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
                assertThat(it.checkAvailability()).isSameAs(report)
            }
        }

        assertThat(probes.get()).isEqualTo(1)
    }

    @Test
    suspend fun `a cancelled run stops and removes its container`() {
        val waiting = CompletableDeferred<Unit>()
        val waitCommand = mock<WaitContainerCmd> {
            on { exec(any<DeferredResultCallback<WaitResponse>>()) } doAnswer {
                waiting.complete(Unit)
                it.getArgument(0)
            }
        }
        val logCommand = mock<LogContainerCmd>(defaultAnswer = RETURNS_SELF) {
            on { exec(any<StreamLoggerCallback>()) } doAnswer {
                it.getArgument<StreamLoggerCallback>(0).apply {
                    onComplete()
                }
            }
        }
        val stopCommand = mock<StopContainerCmd>()
        val removeCommand = mock<RemoveContainerCmd>(defaultAnswer = RETURNS_SELF)
        val client = mock<DockerClient> {
            on { startContainerCmd("container") } doReturn mock<StartContainerCmd>()
            on { waitContainerCmd("container") } doReturn waitCommand
            on { stopContainerCmd("container") } doReturn stopCommand
            on { logContainerCmd("container") } doReturn logCommand
            on { removeContainerCmd("container") } doReturn removeCommand
        }
        val executor = TestExecutor(
            "image:1",
            DockerDaemon(
                clientFactory = {
                    client
                },
                availabilityProbe = {
                    AvailabilityReport.Available
                },
            ),
        )
        val container = CreateContainerResponse().apply {
            id = "container"
        }

        coroutineScope {
            val run = async {
                executor.run(container)
            }
            waiting.await()

            run.cancelAndJoin()
        }

        verify(stopCommand).exec()
        verify(removeCommand).withForce(true)
        verify(removeCommand).exec()
    }
}
