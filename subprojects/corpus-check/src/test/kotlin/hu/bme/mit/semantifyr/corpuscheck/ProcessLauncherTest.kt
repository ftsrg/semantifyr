/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.corpuscheck

import com.github.ajalt.clikt.core.UsageError
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile

class ProcessLauncherTest {

    private val artifactDirectory = Path("artifacts", "Model-1")

    @Test
    fun `the launcher runs its command on the model as json lines into the artifact directory within the timeout, with the options given`() {
        val launcher = ProcessLauncher(Path("semantifyr-gamma"), "mutate", Path("artifacts"), timeoutSeconds = 30, options = listOf("--keep-noticed"))

        val command = launcher.commandLine(Path("Model.gamma"), artifactDirectory)

        assertThat(command).containsExactly(
            "semantifyr-gamma",
            "mutate",
            "--json",
            "-d",
            artifactDirectory.toString(),
            "--timeout-seconds",
            "30",
            "--keep-noticed",
            "Model.gamma",
        )
    }

    @Test
    fun `a model's artifacts go below its corpus, into a folder cleared of the last run and nothing else`(@TempDir directory: Path) {
        val corpus = directory.resolve("corpus").createDirectories()
        val earlier = directory.resolve("artifacts/corpus/Model.gamma/Gone").createDirectories()
        val neighbour = directory.resolve("artifacts/corpus/Other.gamma/report.json").also {
            it.parent.createDirectories()
        }.createFile()
        val java = Path(System.getProperty("java.home"), "bin", "java")

        ProcessLauncher(java, "verify", directory.resolve("artifacts"), timeoutSeconds = null, options = emptyList()).verify(corpus, "Model.gamma")

        assertThat(earlier).doesNotExist()
        assertThat(earlier.parent).isEmptyDirectory()
        assertThat(neighbour).exists()
    }

    @Test
    fun `an artifact folder that overlaps the corpus is refused, and no model is lost`(@TempDir directory: Path) {
        val corpus = directory.resolve("corpus").createDirectories()
        val file = corpus.resolve("Model.gamma").createFile()
        val source = corpus.resolve("unit/Source.gamma").also {
            it.parent.createDirectories()
        }.createFile()
        val java = Path(System.getProperty("java.home"), "bin", "java")

        for (artifactRoot in listOf(directory, corpus, corpus.resolve("artifacts"))) {
            for (model in listOf("Model.gamma", "unit")) {
                assertThatThrownBy {
                    ProcessLauncher(java, "verify", artifactRoot, timeoutSeconds = null, options = emptyList()).verify(corpus, model)
                }.isInstanceOf(UsageError::class.java)
            }
        }

        assertThat(file).exists()
        assertThat(source).exists()
        assertThat(corpus).isDirectoryNotContaining {
            it != file && it != source.parent
        }
    }

    @Test
    fun `without a timeout the launcher verifies the model within its default timeout`() {
        val launcher = ProcessLauncher(Path("semantifyr-gamma"), "verify", Path("artifacts"), timeoutSeconds = null, options = emptyList())

        val command = launcher.commandLine(Path("Model.gamma"), artifactDirectory)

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
