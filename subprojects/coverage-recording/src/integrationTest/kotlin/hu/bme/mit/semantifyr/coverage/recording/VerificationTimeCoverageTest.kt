/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backends.theta.executor.ThetaExecutorKey
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.Step
import hu.bme.mit.semantifyr.coverage.refinementViolations
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.assumeBackendAvailable
import hu.bme.mit.semantifyr.verifier.assumePortfolioAvailable
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

private const val LAMP = "lamps::library::Lamp"
private const val BULB = "lamps::library::Bulb"
private const val FUSE = "lamps::library::Fuse"
private const val COUNTER = "counting::library::Counter"
private const val CHAIN = "lamps::library::Chain"
private const val METER = "lamps::library::Meter"

class VerificationTimeCoverageTest {

    @TempDir
    lateinit var directory: Path

    private suspend fun record(case: String, library: String = "lamps"): RecordedVerification {
        assumePortfolioAvailable(Portfolios.SmartFull)
        return SmallLibrary(directory, library).record(case, Portfolios.SmartFull)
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
    suspend fun `a run-time loop holds what its body ran, and an empty one does not`() {
        // of the backends on every system, nuXmv takes no loop and Spin proves no pass
        assumeBackendAvailable(ThetaExecutorKey)
        val recorded = record("MeteringCase")
        val run = recorded.coverage.case.covered.getValue(CoverageTime.VerificationTime)

        assertThat(recorded.outcome.report.result.verdict).isEqualTo(VerificationVerdict.Passed)
        assertThat(recorded.coverage.case.unknown).isEmpty()
        assertThat(run).contains("$METER.read:1=an element", "$METER.read:3", "$METER.read:4=else")
        assertThat(run).doesNotContain("$METER.read:4=then", "$METER.read:5", "$METER.read:6=an element", "$METER.read:7")
        assertThat(refinementViolations(recorded.coverage)).isEmpty()
    }

    @Test
    suspend fun `what the property does not depend on still runs`() {
        val case = record("UnobservedCase", "counting").coverage.case
        val run = case.covered.getValue(CoverageTime.VerificationTime)

        assertThat(run).contains("$COUNTER.main:2", "$COUNTER.main:7=then", "$COUNTER.main:8")
        assertThat(run).doesNotContain("$COUNTER.main:7=else")
        assertThat(case.steps?.covered).contains(Step("$COUNTER.main:4", "$COUNTER.main:2"))
    }

    @Test
    suspend fun `a choice over elements holds its first and its later ones`() {
        val run = record("ChainCase").coverage.case.covered.getValue(CoverageTime.VerificationTime)

        assertThat(run).contains("$CHAIN.main:1=first element", "$CHAIN.main:1=later element")
    }

    @Test
    suspend fun `one step after another holds the order that runs have, between connected instances only`() {
        val steps = checkNotNull(record("RelayingCase", "relay").coverage.case.steps)

        val send = "relay::library::Source.send:1"
        val receive = "relay::library::Target.receive:1"
        val touch = "relay::library::Bystander.touch:1"
        assertThat(steps.covered).containsExactly(Step(send, receive))
        assertThat(steps.possible).containsExactlyInAnyOrder(
            Step(send, send),
            Step(send, receive),
            Step(receive, send),
            Step(receive, receive),
            Step(touch, touch),
        )
        assertThat(steps.unknown).isEmpty()
    }
}
