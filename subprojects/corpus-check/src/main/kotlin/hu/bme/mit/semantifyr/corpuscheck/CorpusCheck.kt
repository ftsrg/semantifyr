/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.corpuscheck

import com.github.ajalt.clikt.core.CliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.core.ProgramResult
import com.github.ajalt.clikt.core.UsageError
import com.github.ajalt.clikt.core.main
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.default
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.choice
import com.github.ajalt.clikt.parameters.types.long
import com.github.ajalt.clikt.parameters.types.path
import com.github.ajalt.clikt.parameters.types.restrictTo
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.name

class CorpusCheckCommand(
    private val launcherOf: (executable: Path, command: String, artifactRoot: Path, timeoutSeconds: Long?, options: List<String>) -> Launcher = ::ProcessLauncher,
) : CliktCommand("corpus-check") {
    private val launcher by option("--launcher")
        .path(mustExist = true, canBeDir = false)
        .required()
        .help("The launcher to verify with, an installed semantifyr, semantifyr-gamma, or semantifyr-sysml.")

    private val command by option("--command")
        .choice("verify", "mutate")
        .default("verify", defaultForHelp = "verify")
        .help("The launcher's command to run: verify, or mutate, which also asks each case about the mutants of the library. Both are judged by the verdicts of the cases.")

    private val corpora by option("--corpus")
        .path(mustExist = true, canBeFile = false)
        .multiple(required = true)
        .help("A directory holding a manifest.json and the models it lists, repeatable.")

    private val timeoutSeconds by option("-t", "--timeout-seconds")
        .long()
        .restrictTo(min = 1L)
        .help("Timeout per case, in seconds; the launcher's default when not given.")

    private val artifactDirectory by option("-d", "--artifact-directory")
        .path(canBeFile = false)
        .help("Where the launcher writes each model's artifacts, in a folder per corpus; a new temporary directory by default.")

    private val launcherOptions by argument("launcher options")
        .multiple()
        .help("Options passed on to the launcher's command, after --.")

    override fun help(context: Context): String {
        return "Verify the cases of corpus manifests with a launcher and compare each verdict with the manifest's."
    }

    override fun run() {
        val names = corpora.map {
            it.toRealPath().name
        }
        if (names.distinct().size < names.size) {
            throw UsageError("Two corpora have the same folder name, and their artifacts would mix: ${names.joinToString(", ")}")
        }
        val artifactRoot = artifactDirectory?.createDirectories() ?: Files.createTempDirectory("corpus-check-")
        echo("artifacts: $artifactRoot")
        val checker = CorpusChecker(launcherOf(launcher, command, artifactRoot, timeoutSeconds, launcherOptions))
        var failed = 0
        var total = 0
        for (corpus in corpora) {
            for (check in checker.check(corpus)) {
                echo(check)
                total++
                if (!check.passing) {
                    failed++
                }
            }
        }
        echo("$failed of $total cases failed")
        if (failed > 0) {
            throw ProgramResult(1)
        }
    }
}

fun main(arguments: Array<String>) {
    CorpusCheckCommand().main(arguments)
}
