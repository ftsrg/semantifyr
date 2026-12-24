/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.commands

import com.github.ajalt.clikt.command.SuspendingCliktCommand
import com.github.ajalt.clikt.core.Context
import com.github.ajalt.clikt.parameters.arguments.argument
import com.github.ajalt.clikt.parameters.arguments.help
import com.github.ajalt.clikt.parameters.arguments.multiple
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.options.required
import com.github.ajalt.clikt.parameters.types.path
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.coverage.report.CoverageReport
import hu.bme.mit.semantifyr.coverage.report.coveragePage
import hu.bme.mit.semantifyr.coverage.COVERAGE_FILE_NAME
import hu.bme.mit.semantifyr.coverage.CoverageException
import hu.bme.mit.semantifyr.coverage.CoverageResult
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.SuiteFile
import hu.bme.mit.semantifyr.coverage.coverageResultOf
import hu.bme.mit.semantifyr.coverage.readCoverageFile
import hu.bme.mit.semantifyr.coverage.readLibrarySource
import hu.bme.mit.semantifyr.coverage.refinementViolations
import hu.bme.mit.semantifyr.coverage.writeCoverageResult
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.io.path.walk
import kotlin.io.path.writeText

class CoverageCommand : SuspendingCliktCommand("coverage") {
    private val logger by loggerFactory()

    override val printHelpOnEmptyArgs = true

    private val recorded by argument("coverage path")
        .path(mustExist = true)
        .multiple(required = true)
        .help("A folder holding the $COVERAGE_FILE_NAME files of one suite, or one such file, repeatable. The folder's name is the suite's.")

    private val library by option("-l", "--library")
        .path(mustExist = true, canBeFile = false)
        .required()
        .help("The folder of the semantic library the files were recorded with.")

    private val output by option("-o", "--output")
        .path(canBeFile = false)
        .required()
        .help("The folder to write the report into: index.html to read, and result.json for programs.")

    override fun help(context: Context): String {
        return "Merge recorded coverage files and report what the tests reach of a semantic library."
    }

    override suspend fun run() {
        logger.info { "coverage recorded=$recorded library=$library output=$output" }

        val report = try {
            val merged = MergedCoverage.merge(
                recorded.flatMap {
                    readSuite(it)
                },
            )
            CoverageReport(merged, readLibrarySource(library, merged.library))
        } catch (exception: CoverageException) {
            throw CommandExit(ExitCode.Input, exception.message)
        }
        val result = coverageResultOf(report.merged)

        output.createDirectories()
        val page = output.resolve("index.html")
        page.writeText(coveragePage(report, result))
        writeCoverageResult(output.resolve("result.json"), result)

        echoTotals(result)
        echo("report: ${page.toAbsolutePath().normalize()}")
    }

    private fun readSuite(path: Path): List<SuiteFile> {
        val files = if (path.isDirectory()) {
            path.walk().filter {
                it.name == COVERAGE_FILE_NAME
            }.sorted().toList()
        } else {
            listOf(path)
        }
        if (files.isEmpty()) {
            throw CommandExit(ExitCode.Input, "The folder '$path' holds no $COVERAGE_FILE_NAME.")
        }
        val folder = if (path.isDirectory()) {
            path
        } else {
            path.toAbsolutePath().parent
        }
        val suite = folder.toRealPath().name
        return files.map { file ->
            val coverageFile = readCoverageFile(file)
            val violation = refinementViolations(coverageFile).firstOrNull()
            if (violation != null) {
                throw CoverageException("$file covers ${violation.element} at ${violation.coveredAt.wireName} and misses it at ${violation.missingAt.wireName}, so its measurement is wrong.")
            }
            SuiteFile(suite, file, coverageFile)
        }
    }

    private fun echoTotals(result: CoverageResult) {
        for (total in result.totals) {
            echo("${total.time.name} ${total.kind.name}: ${total.covered} of ${total.total}")
        }
        val combinations = result.combinations
        if (combinations != null) {
            echo("Combinations: ${combinations.covered} of ${combinations.total}")
        }
    }
}
