/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.commands

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.common.VerifyOutcomeLine
import hu.bme.mit.semantifyr.cli.common.fakePortfolio
import hu.bme.mit.semantifyr.cli.common.jsonLines
import hu.bme.mit.semantifyr.cli.runCli
import hu.bme.mit.semantifyr.cli.smokeModel
import hu.bme.mit.semantifyr.coverage.MUTATION_FILE_NAME
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.CsvSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.exists

class MutateCommandTest {

    @ParameterizedTest
    @CsvSource(
        "Passed, Success, true",
        "Failed, Success, true",
        "Timeout, Timeout, false",
    )
    suspend fun `a decided case succeeds whatever its verdict, and one that is not has no mutants`(
        verdict: VerificationVerdict,
        exitCode: ExitCode,
        hasMutants: Boolean,
        @TempDir artifacts: Path,
    ) {
        val result = runCli("mutate", "--json", "-d", artifacts.toString(), smokeModel.toString(), portfolio = fakePortfolio("fixed", verdict))

        assertThat(result.statusCode).describedAs(result.output).isEqualTo(exitCode.code)
        val line = jsonLines<VerifyOutcomeLine>(result.stdout).single()
        assertThat(line.exitCode).isEqualTo(ExitCode.of(verdict).code)
        assertThat(Path(line.report).resolveSibling(MUTATION_FILE_NAME).exists()).isEqualTo(hasMutants)
    }
}
