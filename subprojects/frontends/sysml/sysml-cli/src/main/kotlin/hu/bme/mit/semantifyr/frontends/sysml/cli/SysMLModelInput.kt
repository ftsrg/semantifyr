/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.cli

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.convert
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.common.checkInputFile
import java.nio.file.Path

class SysMLModelInput(
    val path: Path,
) {
    fun check() {
        checkInputFile("Model", path, ".sysml")
    }

    fun resolveWorkspace(workspace: Path?): Path {
        val directory = workspace ?: path.toAbsolutePath().parent
        if (!path.toAbsolutePath().normalize().startsWith(directory.toAbsolutePath().normalize())) {
            throw CommandExit(ExitCode.Input, "Model path '$path' is not in the workspace '$directory'.")
        }
        return directory
    }
}

fun SuspendingCliktCommand.sysMLModelArgument() = argument("model path")
    .path()
    .convert {
        SysMLModelInput(it)
    }
    .help("SysML v2 model file.")

fun SuspendingCliktCommand.sysMLWorkspaceOption() = option("--workspace")
    .path(mustExist = true, canBeFile = false)
    .help("The directory whose SysML v2 and KerML files, in it and below it, the model's names resolve in; it holds the model, and is the model's own directory by default.")
