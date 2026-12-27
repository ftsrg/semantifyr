/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.commands

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.multiple
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.path
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.common.checkInputPath
import hu.bme.mit.semantifyr.cli.common.echoWarnings
import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.context.FlattenedCompilationContext
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrModelContext
import hu.bme.mit.semantifyr.verifier.VerificationCase
import org.eclipse.xtext.resource.FileExtensionProvider
import java.nio.file.Path

abstract class BaseSemantifyrCommand(
    name: String,
    private val semantifyrLoader: SemantifyrLoader,
    protected val fileExtensionProvider: FileExtensionProvider,
) : SuspendingCliktCommand(name) {
    override val printHelpOnEmptyArgs = true

    val model by argument("model path")
        .path()
        .help("A Semantifyr model file, or a directory of them.")

    val libraries by option("-l", "--library")
        .path()
        .multiple()
        .help("A library file of the Semantifyr Language, or a directory of them, that the model uses, repeatable.")

    fun checkInputs() {
        checkInputPath("Model", model, fileExtensionProvider.fileExtensions)
        for (library in libraries) {
            checkInputPath("Library", library, fileExtensionProvider.fileExtensions)
        }
    }

    fun readModelContext(): SemantifyrModelContext {
        try {
            return semantifyrLoader
                .startContext()
                .loadLibraryPaths(libraries)
                .loadModelPaths(listOf(model))
                .buildAndResolve()
        } catch (exception: Exception) {
            throw CommandExit(ExitCode.Compilation, exception.message ?: exception::class.simpleName)
        }
    }

    fun compileCase(
        compiler: SemantifyrCompiler,
        case: VerificationCase,
        outputDirectory: Path,
    ): FlattenedCompilationContext {
        val compilation = try {
            compiler.compile(case.classDeclaration, outputDirectory)
        } catch (exception: Exception) {
            throw CommandExit(ExitCode.Compilation, "Compiling ${case.qualifiedName} failed: ${exception.message ?: exception::class.simpleName}")
        }
        echoWarnings(
            case.qualifiedName,
            compilation.warnings.map {
                it.text
            },
        )
        return compilation
    }
}
