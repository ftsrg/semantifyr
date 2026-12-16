/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import com.github.ajalt.clikt.testing.test
import hu.bme.mit.semantifyr.backends.theta.executor.DockerBasedThetaXstsExecutor
import hu.bme.mit.semantifyr.backends.theta.executor.ShellBasedThetaXstsExecutor
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorKey
import hu.bme.mit.semantifyr.cli.common.options.ThetaOptionGroup
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class ThetaOptionGroupTest {

    private class ThetaOptionsCommand : SuspendingCliktCommand("options") {
        val thetaOptions by ThetaOptionGroup()

        override suspend fun run() {
        }
    }

    private suspend fun parse(vararg arguments: String): ThetaOptionGroup {
        val command = ThetaOptionsCommand()
        val result = command.test(arguments.toList()) {
            command.execute(it)
        }
        assertThat(result.statusCode).describedAs(result.output).isZero()
        return command.thetaOptions
    }

    @Test
    suspend fun `the shell choice runs Theta from the path`() {
        val options = parse("--theta-executor", "shell")

        assertThat(options.resolved[ThetaExecutorKey]).isInstanceOf(ShellBasedThetaXstsExecutor::class.java)
    }

    @Test
    suspend fun `the docker choice runs Theta in Docker`() {
        val options = parse("--theta-executor", "docker")

        assertThat(options.resolved[ThetaExecutorKey]).isInstanceOf(DockerBasedThetaXstsExecutor::class.java)
    }
}
