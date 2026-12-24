/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.Step
import hu.bme.mit.semantifyr.coverage.refinementViolations
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.assumePortfolioAvailable
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

private const val LAMP = "lamps::library::Lamp"
private const val BULB = "lamps::library::Bulb"
private const val FUSE = "lamps::library::Fuse"

class VerificationTimeCoverageTest {

    @TempDir
    lateinit var directory: Path

    private suspend fun record(case: String): RecordedVerification {
        assumePortfolioAvailable(Portfolios.SmartFull)
        return Lamps(directory).record(case, Portfolios.SmartFull, CoverageConfiguration(CoverageTime.VerificationTime, recordsSteps = true))
    }

    @Test
    suspend fun `verification-time coverage holds the operations and branches that ran, and not an unreachable one`() {
        val recorded = record("BurningCase")
        val case = recorded.coverage.case
        val run = case.covered.getValue(CoverageTime.VerificationTime)

        assertThat(recorded.outcome.report.result.verdict).isEqualTo(VerificationVerdict.Passed)
        assertThat(case.unknown).isEmpty()
        assertThat(run).contains(
            "$LAMP.press",
            "$LAMP.press:3",
            "$LAMP.press:3=else",
            "$BULB.burn",
            "$BULB.burn:3",
            "$BULB.burn:1=branch 1",
            "$BULB.burn:1=branch 2",
        )
        assertThat(run).doesNotContain("$LAMP.press:3=then", "$LAMP.press:4", "$FUSE.blow")
        assertThat(case.covered.getValue(CoverageTime.CompileTime)).contains("$LAMP.press:4", "$FUSE.blow")
        assertThat(refinementViolations(recorded.coverage)).isEmpty()
    }

    @Test
    suspend fun `one step after another holds the pairs that some run has`() {
        val steps = checkNotNull(record("BurningCase").coverage.case.steps)

        val burning = Step("$BULB.burn:2", "$BULB.burn:2")
        assertThat(steps.covered).containsExactly(burning)
        assertThat(steps.possible).contains(burning, Step("$FUSE.blow:1", "$FUSE.blow:1"))
        assertThat(steps.unknown).isEmpty()
    }
}
