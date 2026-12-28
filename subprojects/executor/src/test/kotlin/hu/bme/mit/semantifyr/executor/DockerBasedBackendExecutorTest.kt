/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.executor

import com.github.dockerjava.api.DockerClient
import com.github.dockerjava.api.command.CreateContainerResponse
import com.github.dockerjava.api.command.KillContainerCmd
import com.github.dockerjava.api.command.LogContainerCmd
import com.github.dockerjava.api.command.RemoveContainerCmd
import com.github.dockerjava.api.command.StartContainerCmd
import com.github.dockerjava.api.command.WaitContainerCmd
import com.github.dockerjava.api.model.Frame
import com.github.dockerjava.api.model.StreamType
import com.github.dockerjava.api.model.WaitResponse
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.RETURNS_SELF
import org.mockito.kotlin.any
import org.mockito.kotlin.doAnswer
import org.mockito.kotlin.doReturn
import org.mockito.kotlin.mock
import org.mockito.kotlin.verify
import org.mockito.kotlin.verifyNoInteractions
import java.io.File
import java.lang.reflect.Proxy
import java.util.concurrent.atomic.AtomicInteger

class DockerBasedBackendExecutorTest {

    private class TestExecutor(
        image: String,
        daemon: DockerDaemon,
    ) : DockerBasedBackendExecutor(image, daemon) {

        suspend fun run(logFile: File?, create: () -> CreateContainerResponse): WaitResponse {
            return runContainer(logFile, create = create)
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

    private class FakeContainer {
        val waiting = CompletableDeferred<Unit>()
        val startCommand = mock<StartContainerCmd>()
        val killCommand = mock<KillContainerCmd>()
        val logCommand = mock<LogContainerCmd>(defaultAnswer = RETURNS_SELF) {
            on { exec(any<StreamLoggerCallback>()) } doAnswer {
                it.getArgument<StreamLoggerCallback>(0).apply {
                    onNext(Frame(StreamType.STDOUT, "output".toByteArray()))
                    onComplete()
                }
            }
        }
        val removeCommand = mock<RemoveContainerCmd>(defaultAnswer = RETURNS_SELF)

        private val waitCommand = mock<WaitContainerCmd> {
            on { exec(any<DeferredResultCallback<WaitResponse>>()) } doAnswer {
                waiting.complete(Unit)
                it.getArgument(0)
            }
        }

        private val client = mock<DockerClient> {
            on { startContainerCmd("container") } doReturn startCommand
            on { waitContainerCmd("container") } doReturn waitCommand
            on { killContainerCmd("container") } doReturn killCommand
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

        fun create(): CreateContainerResponse {
            return CreateContainerResponse().apply {
                id = "container"
            }
        }

        fun verifyRemoved() {
            verify(removeCommand).withForce(true)
            verify(removeCommand).exec()
        }
    }

    @Test
    suspend fun `a cancelled run kills its container, keeps its output and removes it`(@TempDir directory: File) {
        val container = FakeContainer()
        val logFile = directory.resolve("tool.out")

        coroutineScope {
            val run = async {
                container.executor.run(logFile, container::create)
            }
            container.waiting.await()

            run.cancelAndJoin()
        }

        verify(container.killCommand).exec()
        container.verifyRemoved()
        assertThat(logFile).hasContent("output")
    }

    @Test
    suspend fun `an abandoned run kills and removes its container without reading its output`(@TempDir directory: File) {
        val container = FakeContainer()

        coroutineScope {
            val run = async {
                container.executor.run(directory.resolve("tool.out"), container::create)
            }
            container.waiting.await()

            run.cancel(AbandonedException())
        }

        verify(container.killCommand).exec()
        verifyNoInteractions(container.logCommand)
        container.verifyRemoved()
    }

    @Test
    suspend fun `a run cancelled while its container is created removes it without starting it`() {
        val container = FakeContainer()

        coroutineScope {
            launch {
                val run = currentCoroutineContext().job
                container.executor.run(null) {
                    run.cancel()
                    container.create()
                }
            }
        }

        verifyNoInteractions(container.startCommand)
        container.verifyRemoved()
    }

    @Test
    suspend fun `a cancelled run whose directory is gone still removes its container`(@TempDir directory: File) {
        val container = FakeContainer()
        val workingDirectory = directory.resolve("case")

        coroutineScope {
            val run = async {
                container.executor.run(workingDirectory.resolve("tool.out"), container::create)
            }
            container.waiting.await()
            workingDirectory.deleteRecursively()

            run.cancelAndJoin()
        }

        container.verifyRemoved()
    }
}
