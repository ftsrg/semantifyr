/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.cli

import com.github.ajalt.clikt.parsers.CommandLineParser
import com.google.inject.Inject
import hu.bme.mit.semantifyr.cli.common.PortfoliosCommand
import hu.bme.mit.semantifyr.cli.common.RootCommand
import hu.bme.mit.semantifyr.cli.common.execute
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup

class SemantifyrSysMLCommand @Inject constructor(
    verifyCommand: SysMLVerifyCommand,
    compileCommand: SysMLCompileCommand,
    mutateCommand: SysMLMutateCommand,
    portfoliosCommand: PortfoliosCommand,
) : RootCommand(
    "semantifyr-sysml",
    "Verify SysML v2 models with Semantifyr, a framework to support the declarative definition of engineering model semantics. It needs Node.js 26 or newer on PATH.",
    listOf(
        verifyCommand,
        compileCommand,
        mutateCommand,
        portfoliosCommand,
    ),
)

suspend fun main(arguments: Array<String>) {
    val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
    val command = injector.getInstance(SemantifyrSysMLCommand::class.java)
    CommandLineParser.main(command) {
        command.execute(arguments.asList())
    }
}
