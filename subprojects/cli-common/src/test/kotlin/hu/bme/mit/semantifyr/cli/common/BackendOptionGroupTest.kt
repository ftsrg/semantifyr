/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import com.github.ajalt.clikt.testing.test
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backends.theta.executor.DockerBasedThetaXstsExecutor
import hu.bme.mit.semantifyr.backends.theta.executor.ShellBasedThetaXstsExecutor
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorKey
import hu.bme.mit.semantifyr.cli.common.options.BackendOptionGroup
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class BackendOptionGroupTest {

    private val first = fakePortfolio("first", VerificationVerdict.Passed)

    private val second = fakePortfolio("second", VerificationVerdict.Passed)

    private val portfolioProvider = object : PortfolioProvider {
        override val portfolios = listOf(
            first,
            second,
        )
        override val defaultPortfolio = second
    }

    private class BackendOptionsCommand(
        portfolioProvider: PortfolioProvider,
    ) : SuspendingCliktCommand("options") {
        val backendOptions by BackendOptionGroup(portfolioProvider)

        override suspend fun run() {
        }
    }

    private suspend fun parse(vararg arguments: String): BackendOptionGroup {
        val command = BackendOptionsCommand(portfolioProvider)
        val result = command.test(arguments.toList()) {
            command.execute(it)
        }
        assertThat(result.statusCode).describedAs(result.output).isZero()
        return command.backendOptions
    }

    @Test
    suspend fun `without the portfolio option the provider's default portfolio runs`() {
        assertThat(parse().portfolio).isSameAs(second)
    }

    @Test
    suspend fun `the portfolio option chooses the portfolio it names`() {
        assertThat(parse("--portfolio", first.id).portfolio).isSameAs(first)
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
