/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.corpuscheck

import com.github.ajalt.clikt.core.UsageError
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.exists
import kotlin.io.path.name

class LauncherRun(
    val exitCode: Int,
    val stdout: String,
)

fun interface Launcher {
    fun verify(corpus: Path, file: String): LauncherRun
}

class ProcessLauncher(
    private val executable: Path,
    private val command: String,
    private val artifactRoot: Path,
    private val timeoutSeconds: Long?,
    private val options: List<String>,
) : Launcher {
    @OptIn(ExperimentalPathApi::class)
    override fun verify(corpus: Path, file: String): LauncherRun {
        val model = corpus.resolve(file)
        val artifactDirectory = artifactRoot.resolve(corpus.toRealPath().name).resolve(file)
        val cleared = realPathOf(artifactDirectory)
        val overlapsModels = listOf(realPathOf(corpus), realPathOf(model)).any {
            it.startsWith(cleared) || cleared.startsWith(it)
        }
        if (overlapsModels) {
            throw UsageError("The artifacts of $file would go to $artifactDirectory, which is cleared first and overlaps the corpus $corpus")
        }
        artifactDirectory.deleteRecursively()
        artifactDirectory.createDirectories()
        val process = ProcessBuilder(commandLine(model, artifactDirectory))
            .redirectError(ProcessBuilder.Redirect.INHERIT)
            .start()
        val stdout = process.inputStream.bufferedReader().use {
            it.readText()
        }
        return LauncherRun(process.waitFor(), stdout)
    }

    private fun realPathOf(path: Path): Path {
        val absolute = path.toAbsolutePath().normalize()
        if (absolute.exists()) {
            return absolute.toRealPath()
        }
        return realPathOf(absolute.parent).resolve(absolute.name)
    }

    fun commandLine(
        model: Path,
        artifactDirectory: Path,
    ): List<String> {
        val commandLine = mutableListOf(executable.toString(), command, "--json", "-d", artifactDirectory.toString())
        if (timeoutSeconds != null) {
            commandLine += listOf("--timeout-seconds", timeoutSeconds.toString())
        }
        commandLine += options
        commandLine += model.toString()
        return commandLine
    }
}
