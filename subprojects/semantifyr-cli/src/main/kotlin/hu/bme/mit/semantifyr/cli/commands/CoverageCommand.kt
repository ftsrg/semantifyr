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
import hu.bme.mit.semantifyr.coverage.COVERAGE_FILE_NAME
import hu.bme.mit.semantifyr.coverage.CoverageException
import hu.bme.mit.semantifyr.coverage.CoverageResult
import hu.bme.mit.semantifyr.coverage.MUTATION_FILE_NAME
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.coverageResultOf
import hu.bme.mit.semantifyr.coverage.readLibrarySource
import hu.bme.mit.semantifyr.coverage.readSuites
import hu.bme.mit.semantifyr.coverage.report.coveragePage
import hu.bme.mit.semantifyr.coverage.writeCoverageResult
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import kotlin.io.path.createDirectories
import kotlin.io.path.name
import kotlin.io.path.writeText

class CoverageCommand : SuspendingCliktCommand("coverage") {
    private val logger by loggerFactory()

    override val printHelpOnEmptyArgs = true

    private val recorded by argument("coverage path")
        .path(mustExist = true)
        .multiple(required = true)
        .help("A folder holding the $COVERAGE_FILE_NAME or $MUTATION_FILE_NAME files of one suite, or one such file, repeatable. The folder's name is the suite's.")

    private val library by option("-l", "--library")
        .path(mustExist = true, canBeFile = false)
        .required()
        .help("The folder of the semantic library the files were recorded with.")

    private val output by option("-o", "--output")
        .path(canBeFile = false)
        .required()
        .help("The folder to write the report into: index.html to read, and result.json for programs.")

    override fun help(context: Context): String {
        return "Merge the files of verify --coverage and of mutate, and report what the tests reach and notice of a semantic library."
    }

    override suspend fun run() {
        logger.info { "coverage recorded=$recorded library=$library output=$output" }

        try {
            report()
        } catch (exception: CoverageException) {
            throw CommandExit(ExitCode.Input, exception.message)
        }
    }

    private fun report() {
        val suites = readSuites(recorded)
        val merged = MergedCoverage.merge(suites.coverage, suites.mutation)
        val page = coveragePage(merged, readLibrarySource(library, merged.library))
        val result = coverageResultOf(merged)

        output.createDirectories()
        val pagePath = output.resolve("index.html")
        pagePath.writeText(page)
        writeCoverageResult(output.resolve("result.json"), result)

        echoTotals(result)
        echo("report: ${pagePath.toAbsolutePath().normalize()}")
    }

    private fun echoTotals(result: CoverageResult) {
        for (total in result.totals) {
            echo("${total.time.name} ${total.kind.name}: ${total.count.covered} of ${total.count.total}")
        }
        val featurePairs = result.featurePairs
        if (featurePairs != null) {
            echo("Feature pairs: ${featurePairs.covered} of ${featurePairs.total}")
        }
        val mutants = result.mutation?.count
        if (mutants != null) {
            echo("Noticed mutants: ${mutants.noticed} of ${mutants.total}, ${mutants.contained} of them contained in some case")
        }
    }
}
