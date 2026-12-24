/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.coverage.Combination
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.refinementViolations
import hu.bme.mit.semantifyr.verifier.fakeMetadata
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.xtext.resource.SaveOptions
import org.eclipse.xtext.serializer.ISerializer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.readText
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Duration.Companion.seconds

private const val LAMP = "lamps::library::Lamp"
private const val FUSE = "lamps::library::Fuse"
private const val SENSOR = "lamps::library::Sensor"
private const val BULB = "lamps::library::Bulb"

class CoverageRecordingTest {

    @TempDir
    lateinit var directory: Path

    private val compileTime = CoverageConfiguration(CoverageTime.CompileTime)
    private val verificationTime = CoverageConfiguration(CoverageTime.VerificationTime)

    private fun result(verdict: VerificationVerdict): BackendVerificationResult {
        return BackendVerificationResult(verdict = verdict, metadata = fakeMetadata("scripted"), isTrusted = verdict.isDecisive)
    }

    private fun portfolio(verdict: VerificationVerdict, rounds: VerificationVerdict): ScriptedPortfolio {
        return ScriptedPortfolio { run, _ ->
            if (run == 1) {
                result(verdict)
            } else {
                result(rounds)
            }
        }
    }

    private suspend fun recordCompiled(case: String): RecordedVerification {
        return SmallLibrary(directory).record(case, portfolio(VerificationVerdict.Passed, VerificationVerdict.Failed), compileTime)
    }

    @Test
    suspend fun `static coverage follows what the library contains by itself, and every redefinition a call may reach`() {
        val covered = recordCompiled("UnpluggedCase").coverage.case.covered.getValue(CoverageTime.Static)

        assertThat(covered).contains(LAMP, "$LAMP.fuse", FUSE, "$FUSE.blow", "$LAMP.main:2", "$LAMP.press:2")
        assertThat(covered).doesNotContain("$LAMP.neverCalled", "$LAMP.neverCalled:1", "lamps::library::OpenContact", "$BULB.burn")
    }

    @Test
    suspend fun `compile-time coverage holds what was built and the way each compile-time operation went`() {
        val covered = recordCompiled("BurningCase").coverage.case.covered.getValue(CoverageTime.CompileTime)

        assertThat(covered).contains(
            LAMP,
            BULB,
            "$LAMP.contact",
            "$LAMP.bulbs",
            "lamps::library::ClosedContact",
            "$LAMP.main:1=then",
            "$LAMP.main:2",
            "$LAMP.press:1=several",
            "$LAMP.press:3",
            "$BULB.burn:3",
        )
        assertThat(covered).doesNotContain("$LAMP.main:1=else", "$LAMP.main:3", "$LAMP.press:1=none", "lamps::library::OpenContact")
    }

    @Test
    suspend fun `the shapes of one instance are combined`() {
        val case = recordCompiled("BurningCase").coverage.case

        assertThat(case.covered.getValue(CoverageTime.CompileTime)).contains("$LAMP.contact=ClosedContact", "$LAMP.bulbs=several")
        assertThat(case.combinations).contains(Combination.of("$LAMP.contact=ClosedContact", "$LAMP.bulbs=several"))
    }

    @Test
    suspend fun `an instance has a shape for each reference to its class and for what holds it`() {
        val case = recordCompiled("BurningCase").coverage.case

        assertThat(case.combinations).filteredOn {
            it.first.startsWith(FUSE)
        }.containsExactlyInAnyOrder(
            Combination.of("$FUSE/holder=Lamp.fuse", "$SENSOR.fuse/referrers=several"),
            Combination.of("$FUSE/holder=Panel.fuse", "$SENSOR.fuse/referrers=none"),
        )
    }

    @Test
    suspend fun `the catalogue comes from the library alone`() {
        val burning = recordCompiled("BurningCase").coverage.library
        val unplugged = recordCompiled("UnpluggedCase").coverage.library

        assertThat(unplugged).isEqualTo(burning)
        assertThat(burning.files.map { it.path }).containsExactly("electric/library.semantifyr")
        assertThat(burning.elements.single { it.id == "lamps::library::Contact" }.notMeasured).isEqualTo("abstract")
        assertThat(burning.elements.single { it.id == "$LAMP.neverCalled:1" }.notMeasured).contains("never holds")
        assertThat(burning.elements.single { it.id == LAMP }.shapes).contains("$LAMP.contact=absent", "$LAMP.contact=OpenContact", "$LAMP.bulbs=none")
    }

    @Test
    suspend fun `a round that decides nothing leaves its elements unknown and the verdict as it is`() {
        val recorded = SmallLibrary(directory).record("BurningCase", portfolio(VerificationVerdict.Passed, VerificationVerdict.Inconclusive), verificationTime)

        assertThat(recorded.outcome.report.result.verdict).isEqualTo(VerificationVerdict.Passed)
        assertThat(recorded.coverage.case.covered.getValue(CoverageTime.VerificationTime)).isEmpty()
        assertThat(recorded.coverage.case.unknown).contains("$LAMP.press", "$LAMP.press:2", "$BULB.burn:1=branch 1")
    }

    @Test
    suspend fun `rounds that run out of time leave their elements unknown and the verdict as it is`() {
        val portfolio = ScriptedPortfolio { run, _ ->
            if (run > 1) {
                delay(10.minutes)
            }
            result(VerificationVerdict.Failed)
        }

        val recorded = SmallLibrary(directory).record("BurningCase", portfolio, verificationTime, timeout = 10.seconds)

        assertThat(recorded.outcome.report.result.verdict).isEqualTo(VerificationVerdict.Failed)
        assertThat(recorded.coverage.case.unknown).contains("$LAMP.press")
    }

    @Test
    suspend fun `a round that fails leaves the verdict as it is`() {
        val portfolio = ScriptedPortfolio { run, _ ->
            check(run == 1)
            result(VerificationVerdict.Passed)
        }

        val outcome = SmallLibrary(directory).verifier(portfolio, verificationTime).verify(SmallLibrary(directory).case("BurningCase"))

        assertThat(outcome.report.result.verdict).isEqualTo(VerificationVerdict.Passed)
        assertThat(outcome.reportPath).exists()
    }

    @Test
    suspend fun `recording does not change the model the verdict is asked of`() {
        val lamps = SmallLibrary(directory)
        val serializer = lamps.injector.getInstance(ISerializer::class.java)
        val models = mutableListOf<String>()
        val portfolio = ScriptedPortfolio { _, request ->
            models += serializer.serialize(request.inlinedOxsts, SaveOptions.defaultOptions())
            result(VerificationVerdict.Failed)
        }

        lamps.verifier(portfolio, null).verify(lamps.case("BurningCase"))
        lamps.verifier(portfolio, CoverageConfiguration(CoverageTime.VerificationTime, recordsSteps = true)).verify(lamps.case("BurningCase"))

        assertThat(models[1]).isEqualTo(models[0])
        assertThat(models[2]).contains("coverage")
    }

    @Test
    suspend fun `cases compiled side by side do not mix`() {
        val alone = listOf("BurningCase", "UnpluggedCase").associateWith {
            recordCompiled(it).coverage
        }

        val together = coroutineScope {
            List(8) { index ->
                async(Dispatchers.Default) {
                    val name = alone.keys.elementAt(index % 2)
                    name to SmallLibrary(directory.resolve("run-$index")).record(name, portfolio(VerificationVerdict.Passed, VerificationVerdict.Failed), compileTime).coverage
                }
            }.awaitAll()
        }

        assertThat(together).allSatisfy { (name, coverage) ->
            assertThat(coverage).isEqualTo(alone.getValue(name))
            assertThat(refinementViolations(coverage)).isEmpty()
        }
    }

    @Test
    suspend fun `without recording no coverage file is written`() {
        val lamps = SmallLibrary(directory)

        val outcome = lamps.verifier(portfolio(VerificationVerdict.Passed, VerificationVerdict.Failed), null).verify(lamps.case("BurningCase"))

        assertThat(outcome.reportPath.resolveSibling("coverage.json")).doesNotExist()
        assertThat(outcome.reportPath.readText()).doesNotContain("coverage")
    }
}
