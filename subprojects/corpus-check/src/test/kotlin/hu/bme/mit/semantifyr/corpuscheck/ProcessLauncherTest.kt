/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.corpuscheck

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

class ProcessLauncherTest {

    private val artifactDirectory = Path("artifacts", "Model-1")

    @Test
    fun `the launcher verifies the model as json lines into the artifact directory within the timeout, with the options given`() {
        val launcher = ProcessLauncher(Path("semantifyr-gamma"), Path("artifacts"), timeoutSeconds = 30, options = listOf("--coverage", "static"))

        val command = launcher.command(Path("Model.gamma"), artifactDirectory)

        assertThat(command).containsExactly(
            "semantifyr-gamma",
            "verify",
            "--json",
            "-d",
            artifactDirectory.toString(),
            "--timeout-seconds",
            "30",
            "--coverage",
            "static",
            "Model.gamma",
        )
    }

    @Test
    fun `without a timeout the launcher verifies the model within its default timeout`() {
        val launcher = ProcessLauncher(Path("semantifyr-gamma"), Path("artifacts"), timeoutSeconds = null, options = emptyList())

        val command = launcher.command(Path("Model.gamma"), artifactDirectory)

        assertThat(command).containsExactly(
            "semantifyr-gamma",
            "verify",
            "--json",
            "-d",
            artifactDirectory.toString(),
            "Model.gamma",
        )
    }
}
