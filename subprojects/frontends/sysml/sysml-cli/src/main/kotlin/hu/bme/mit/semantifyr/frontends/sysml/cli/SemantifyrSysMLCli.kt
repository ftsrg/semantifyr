/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.cli

import com.github.ajalt.clikt.parsers.CommandLineParser
import com.google.inject.Inject
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.common.PortfoliosCommand
import hu.bme.mit.semantifyr.cli.common.RootCommand
import hu.bme.mit.semantifyr.cli.common.execute
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import java.nio.file.Path

internal const val SYSML_FILE_SUFFIX = ".sysml"

internal const val MODEL_HELP = "SysML v2 model file."

internal const val WORKSPACE_HELP = "The directory whose SysML v2 and KerML files, in it and below it, the model's names resolve in; it holds the model, and is the model's own directory by default."

internal fun resolveWorkspace(model: Path, workspace: Path?): Path {
    val directory = workspace ?: model.toAbsolutePath().parent
    if (!model.toAbsolutePath().normalize().startsWith(directory.toAbsolutePath().normalize())) {
        throw CommandExit(ExitCode.Input, "Model path '$model' is not in the workspace '$directory'.")
    }
    return directory
}

class SemantifyrSysMLCommand @Inject constructor(
    verifyCommand: SysMLVerifyCommand,
    compileCommand: SysMLCompileCommand,
) : RootCommand(
    "semantifyr-sysml",
    "Verify SysML v2 models with Semantifyr, a framework to support the declarative definition of engineering model semantics. It needs Node.js 22 or newer on PATH.",
    listOf(
        verifyCommand,
        compileCommand,
        PortfoliosCommand(),
    ),
)

suspend fun main(arguments: Array<String>) {
    val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
    val command = injector.getInstance(SemantifyrSysMLCommand::class.java)
    CommandLineParser.main(command) {
        command.execute(arguments.asList())
    }
}
