/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.cli

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.convert
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.types.path
import com.google.inject.Injector
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.common.checkInputFile
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaModelPackage
import hu.bme.mit.semantifyr.frontends.gamma.reader.GammaReader
import java.nio.file.Path

class GammaModelInput(
    val path: Path,
) {
    fun check() {
        checkInputFile(
            "Model",
            path,
            ".gamma",
            ".gcd",
        )
    }

    fun read(gammaInjector: Injector, workspace: Path?): GammaModelPackage {
        try {
            return gammaInjector.getInstance(GammaReader::class.java).readGammaFile(path.toFile(), workspace)
        } catch (exception: Exception) {
            throw CommandExit(ExitCode.Compilation, exception.message ?: exception::class.simpleName)
        }
    }
}

fun SuspendingCliktCommand.gammaModelArgument() = argument("model path")
    .path()
    .convert {
        GammaModelInput(it)
    }
    .help("A Gamma model file, ending in .gamma or .gcd.")
