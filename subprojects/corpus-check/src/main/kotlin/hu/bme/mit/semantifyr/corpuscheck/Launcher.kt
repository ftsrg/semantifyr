/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.corpuscheck

import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.createDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.isDirectory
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
    private val artifactRoot: Path,
    private val timeoutSeconds: Long?,
    private val options: List<String>,
) : Launcher {
    @OptIn(ExperimentalPathApi::class)
    override fun verify(corpus: Path, file: String): LauncherRun {
        val artifactDirectory = artifactRoot.resolve(corpus.toRealPath().name).resolve(file)
        // with the corpus itself as the artifact folder, this path is the model
        if (artifactDirectory.isDirectory()) {
            artifactDirectory.deleteRecursively()
        }
        artifactDirectory.createDirectories()
        val process = ProcessBuilder(command(corpus.resolve(file), artifactDirectory))
            .redirectError(ProcessBuilder.Redirect.INHERIT)
            .start()
        val stdout = process.inputStream.bufferedReader().use {
            it.readText()
        }
        return LauncherRun(process.waitFor(), stdout)
    }

    fun command(
        model: Path,
        artifactDirectory: Path,
    ): List<String> {
        val command = mutableListOf(executable.toString(), "verify", "--json", "-d", artifactDirectory.toString())
        if (timeoutSeconds != null) {
            command += listOf("--timeout-seconds", timeoutSeconds.toString())
        }
        command += options
        command += model.toString()
        return command
    }
}
