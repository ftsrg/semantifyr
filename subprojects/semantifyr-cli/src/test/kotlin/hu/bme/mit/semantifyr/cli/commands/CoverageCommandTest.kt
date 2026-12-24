/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.commands

import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.coverage.machineLibrary
import hu.bme.mit.semantifyr.cli.coverage.unitCases
import hu.bme.mit.semantifyr.cli.runCli
import hu.bme.mit.semantifyr.coverage.COVERAGE_FILE_NAME
import hu.bme.mit.semantifyr.coverage.CaseCoverage
import hu.bme.mit.semantifyr.coverage.CoverageResult
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.writeCoverageFile
import kotlinx.serialization.json.Json
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.createDirectory
import kotlin.io.path.readText
import kotlin.io.path.writeText

class CoverageCommandTest {

    @TempDir
    lateinit var directory: Path

    private val suite: Path
        get() {
            return directory.resolve("unit")
        }

    private val output: Path
        get() {
            return directory.resolve("report")
        }

    @BeforeEach
    fun writeSuite() {
        for (file in unitCases) {
            val folder = suite.resolve(file.case.name.substringAfterLast("::")).createDirectories()
            writeCoverageFile(folder.resolve(COVERAGE_FILE_NAME), file)
        }
    }

    @Test
    suspend fun `merges the files below a folder into a page and a result`() {
        val result = runCli("coverage", suite.toString(), "-l", machineLibrary.toString(), "-o", output.toString())

        assertThat(result.statusCode).describedAs(result.output).isZero()
        assertThat(output.resolve("index.html")).exists()
        val written = Json.decodeFromString<CoverageResult>(output.resolve("result.json").readText())
        assertThat(
            written.suites.map {
                it.name to it.cases
            },
        ).containsExactly("unit" to unitCases.size)
    }

    @Test
    suspend fun `a library that has changed since the recording is an input error`() {
        val changed = directory.resolve("library").createDirectory()
        machineLibrary.toFile().copyRecursively(changed.toFile())
        changed.resolve("Machines.semantifyr").writeText("package machines")

        val result = runCli("coverage", suite.toString(), "-l", changed.toString(), "-o", output.toString())

        assertThat(result.statusCode).isEqualTo(ExitCode.Input.code)
        assertThat(result.stderr).contains(unitCases.first().library.fingerprint)
        assertThat(output).doesNotExist()
    }

    @Test
    suspend fun `a file that covers an element later and misses it earlier is an input error`() {
        val file = unitCases.first()
        val statement = file.library.elements.first {
            it.kind == ElementKind.Statement && it.notMeasured == null
        }.id
        val covered = mapOf(CoverageTime.Static to setOf(statement), CoverageTime.CompileTime to emptySet(), CoverageTime.VerificationTime to setOf(statement))
        val broken = suite.resolve("broken").createDirectory().resolve(COVERAGE_FILE_NAME)
        writeCoverageFile(broken, file.copy(case = CaseCoverage("Broken", "model", covered)))

        val result = runCli("coverage", suite.toString(), "-l", machineLibrary.toString(), "-o", output.toString())

        assertThat(result.statusCode).isEqualTo(ExitCode.Input.code)
        assertThat(result.stderr).contains(broken.toString(), statement, "verification-time", "compile-time")
        assertThat(output).doesNotExist()
    }

    @Test
    suspend fun `a folder without coverage files is an input error`() {
        val empty = directory.resolve("empty").createDirectory()

        val result = runCli("coverage", empty.toString(), "-l", machineLibrary.toString(), "-o", output.toString())

        assertThat(result.statusCode).isEqualTo(ExitCode.Input.code)
    }
}
