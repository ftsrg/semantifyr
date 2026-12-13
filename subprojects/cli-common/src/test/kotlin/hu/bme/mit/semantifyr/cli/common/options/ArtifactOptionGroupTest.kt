/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common.options

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.parameters.groups.provideDelegate
import com.github.ajalt.clikt.testing.test
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.common.execute
import hu.bme.mit.semantifyr.cli.common.withTemporaryRoot
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createFile

class ArtifactOptionGroupTest {

    private class ArtifactCommand : SuspendingCliktCommand("artifacts") {
        val artifactOptions by ArtifactOptionGroup()

        override suspend fun run() {
        }
    }

    private suspend fun defaultArtifactOptions(): ArtifactOptionGroup {
        val command = ArtifactCommand()
        val result = command.test(emptyList()) {
            command.execute(it)
        }
        assertThat(result.statusCode).describedAs(result.output).isZero()
        return command.artifactOptions
    }

    @Test
    suspend fun `checking the default artifact directory creates none`(@TempDir temporaryRoot: Path) {
        val artifactOptions = defaultArtifactOptions()

        withTemporaryRoot(temporaryRoot) {
            artifactOptions.checkOutputDirectory()
        }

        assertThat(temporaryRoot).isEmptyDirectory()
    }

    @Test
    suspend fun `the default artifact directory is created at first use and removed when it stays empty`(@TempDir temporaryRoot: Path) {
        val artifactOptions = defaultArtifactOptions()

        val directory = withTemporaryRoot(temporaryRoot) {
            artifactOptions.resolvedOutputDirectory
        }
        assertThat(directory).isDirectory().hasParentRaw(temporaryRoot)
        artifactOptions.removeTemporaryDirectoryIfEmpty()

        assertThat(temporaryRoot).isEmptyDirectory()
    }

    @Test
    suspend fun `a default artifact directory that cannot be created is an output error`(@TempDir directory: Path) {
        val artifactOptions = defaultArtifactOptions()

        val exit = assertThrows<CommandExit> {
            withTemporaryRoot(directory.resolve("absent")) {
                artifactOptions.resolvedOutputDirectory
            }
        }

        assertThat(exit.statusCode).isEqualTo(ExitCode.Output.code)
    }

    @Test
    suspend fun `a default artifact directory holding an artifact is kept`(@TempDir temporaryRoot: Path) {
        val artifactOptions = defaultArtifactOptions()

        val directory = withTemporaryRoot(temporaryRoot) {
            artifactOptions.resolvedOutputDirectory
        }
        directory.resolve("report.json").createFile()
        artifactOptions.removeTemporaryDirectoryIfEmpty()

        assertThat(directory).isDirectory()
    }
}
