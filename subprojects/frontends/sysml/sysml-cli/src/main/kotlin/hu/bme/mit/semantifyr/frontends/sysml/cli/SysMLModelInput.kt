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
import com.github.ajalt.clikt.parameters.types.path
import hu.bme.mit.semantifyr.cli.common.checkInputFile
import java.nio.file.Path

class SysMLModelInput(
    val path: Path,
) {
    fun check() {
        checkInputFile("Model", path, ".sysml")
    }
}

fun SuspendingCliktCommand.sysMLModelArgument() = argument("model path")
    .path()
    .convert {
        SysMLModelInput(it)
    }
    .help("SysML v2 model file.")
