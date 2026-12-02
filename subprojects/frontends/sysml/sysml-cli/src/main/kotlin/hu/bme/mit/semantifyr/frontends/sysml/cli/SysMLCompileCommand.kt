/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.cli

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import com.google.inject.Inject
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.common.checkInputFile
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.SysMLv2Compiler
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import org.eclipse.xtext.resource.FileExtensionProvider
import kotlin.io.path.nameWithoutExtension

class SysMLCompileCommand @Inject constructor(
    private val fileExtensionProvider: FileExtensionProvider,
    private val compiler: SysMLv2Compiler,
) : SuspendingCliktCommand("compile") {
    private val logger by loggerFactory()

    override val printHelpOnEmptyArgs = true

    private val model by argument("model path")
        .path()
        .help(MODEL_HELP)

    private val outputPath by option("-o", "--output")
        .path(canBeDir = false)
        .help("Output file.")

    private val workspace by option("--workspace")
        .path(mustExist = true, canBeFile = false)
        .help(WORKSPACE_HELP)

    override fun help(context: Context): String {
        return "Compile a SysML v2 model to a Semantifyr model."
    }

    override suspend fun run() {
        logger.info {
            "compile model=$model workspace=$workspace output=$outputPath"
        }

        checkInputFile("Model", model, SYSML_FILE_SUFFIX)
        val modelWorkspace = resolveWorkspace(model, workspace)
        val target = outputPath ?: model.resolveSibling("${model.nameWithoutExtension}.${fileExtensionProvider.primaryFileExtension}")

        echo("Compiling $model to $target")
        try {
            compiler.compile(model, modelWorkspace, target)
        } catch (exception: Exception) {
            throw CommandExit(ExitCode.Compilation, exception.message ?: exception::class.simpleName)
        }
    }
}
