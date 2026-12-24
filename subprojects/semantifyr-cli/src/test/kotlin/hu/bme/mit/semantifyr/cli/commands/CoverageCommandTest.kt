/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.commands

import com.github.ajalt.clikt.testing.CliktCommandTestResult
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.runCli
import hu.bme.mit.semantifyr.coverage.COVERAGE_FILE_NAME
import hu.bme.mit.semantifyr.coverage.CaseCoverage
import hu.bme.mit.semantifyr.coverage.CoverageFile
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.libraryFileOf
import hu.bme.mit.semantifyr.coverage.libraryOf
import hu.bme.mit.semantifyr.coverage.writeCoverageFile
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

class CoverageCommandTest {

    @TempDir
    lateinit var directory: Path

    private val library by lazy {
        directory.resolve("library").createDirectories()
    }

    private val suite by lazy {
        directory.resolve("unit").createDirectories()
    }

    private val output by lazy {
        directory.resolve("report")
    }

    @BeforeEach
    fun recordOneCase() {
        val source = library.resolve("Doors.semantifyr")
        source.writeText("package doors\nclass Door")
        val door = LibraryElement("doors::Door", ElementKind.Class, "Door", "Doors.semantifyr", 2, 2)
        val case = CaseCoverage("doors::Opens", "doors.semantifyr", mapOf(CoverageTime.Static to setOf(door.id)))
        writeCoverageFile(suite.resolve(COVERAGE_FILE_NAME), CoverageFile(libraryOf(listOf(libraryFileOf(library, source)), listOf(door)), case))
    }

    private suspend fun report(recorded: Path): CliktCommandTestResult {
        return runCli("coverage", recorded.toString(), "-l", library.toString(), "-o", output.toString())
    }

    @Test
    suspend fun `writes a page and a result`() {
        val result = report(suite)

        assertThat(result.statusCode).describedAs(result.output).isZero()
        assertThat(output.resolve("index.html")).exists()
        assertThat(output.resolve("result.json")).exists()
    }

    @Test
    suspend fun `files that do not fit the library are an input error, and nothing is written`() {
        library.resolve("Doors.semantifyr").writeText("package doors")

        val result = report(suite)

        assertThat(result.statusCode).isEqualTo(ExitCode.Input.code)
        assertThat(output).doesNotExist()
    }

    @Test
    suspend fun `a folder without coverage files is an input error`() {
        val result = report(directory.resolve("empty").createDirectories())

        assertThat(result.statusCode).isEqualTo(ExitCode.Input.code)
    }
}
