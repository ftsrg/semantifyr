/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.FeaturePair
import hu.bme.mit.semantifyr.coverage.refinementViolations
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.xtext.resource.SaveOptions
import org.eclipse.xtext.serializer.ISerializer
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.time.Duration
import kotlin.time.Duration.Companion.hours
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Duration.Companion.minutes

private const val LAMP = "lamps::library::Lamp"
private const val FUSE = "lamps::library::Fuse"
private const val PANEL = "lamps::library::Panel"
private const val SENSOR = "lamps::library::Sensor"
private const val BULB = "lamps::library::Bulb"
private const val METER = "lamps::library::Meter"
private const val OPEN_CONTACT = "lamps::library::OpenContact"
private const val CLOSED_CONTACT = "lamps::library::ClosedContact"

class CoverageRecordingTest {

    @TempDir
    lateinit var directory: Path

    private lateinit var lamps: SmallLibrary

    private val compileTime = CoverageConfiguration(CoverageTime.CompileTime)
    private val verificationTime = CoverageConfiguration(CoverageTime.VerificationTime)

    @BeforeEach
    fun loadLamps() {
        lamps = SmallLibrary(directory)
    }

    private fun passing(): ScriptedPortfolio {
        return ScriptedPortfolio { _, _ ->
            scriptedResult(VerificationVerdict.Passed)
        }
    }

    private suspend fun coveredBy(case: String): Map<CoverageTime, Set<String>> {
        val coverage = lamps.record(case, passing(), compileTime).coverage
        assertThat(refinementViolations(coverage)).isEmpty()
        return coverage.case.covered
    }

    @Test
    suspend fun `static coverage follows what the library contains by itself, and not what nothing calls`() {
        val covered = coveredBy("UnpluggedCase").getValue(CoverageTime.Static)

        assertThat(covered).contains(LAMP, "$LAMP.fuse", FUSE, "$FUSE.blow", "$LAMP.main:2", "$LAMP.press:2")
        assertThat(covered).doesNotContain("$LAMP.neverCalled", "$LAMP.neverCalled:1", OPEN_CONTACT, "$BULB.burn")
    }

    @Test
    suspend fun `a call reaches every target it may have, and compiles only the one of its holder`() {
        val covered = coveredBy("TwoLampsCase")

        assertThat(covered[CoverageTime.Static]).contains("$LAMP.isLit", "$OPEN_CONTACT.isClosed", "$CLOSED_CONTACT.isClosed")
        assertThat(covered[CoverageTime.CompileTime]).contains("$LAMP.isLit", "$CLOSED_CONTACT.isClosed").doesNotContain("$OPEN_CONTACT.isClosed")
    }

    @Test
    suspend fun `static coverage holds what no test names, a global feature, one a pattern derives, and the opposite of a named one`() {
        assertThat(coveredBy("TwoLampsCase").values).allSatisfy {
            assertThat(it).contains("lamps::library::supply", "lamps::library::Supply", "$LAMP.others")
        }
        assertThat(coveredBy("ChainCase").values).allSatisfy {
            assertThat(it).contains("$BULB.chain")
        }
    }

    @Test
    suspend fun `a traced property is reached without a call`() {
        assertThat(coveredBy("MeteringCase").values).allSatisfy {
            assertThat(it).contains("$METER.hasRead")
        }
    }

    @Test
    suspend fun `compile-time coverage holds what was built and the way each compile-time operation went`() {
        val covered = coveredBy("BurningCase").getValue(CoverageTime.CompileTime)

        assertThat(covered).contains(
            LAMP,
            BULB,
            CLOSED_CONTACT,
            "$LAMP.contact",
            "$LAMP.bulbs",
            "$LAMP.main:1=then",
            "$LAMP.main:2",
            "$LAMP.press:1=several",
            "$LAMP.press:3",
            "$BULB.burn:3",
        )
        assertThat(covered).doesNotContain("$LAMP.main:1=else", "$LAMP.main:3", "$LAMP.press:1=none", OPEN_CONTACT)
    }

    @Test
    suspend fun `a feature is told by how the test fills it`() {
        assertThat(coveredBy("BurningCase").getValue(CoverageTime.CompileTime)).contains("$LAMP.contact=ClosedContact", "$LAMP.bulbs=several", "$PANEL.guarded=not redefined")
        assertThat(coveredBy("UnpluggedCase").getValue(CoverageTime.CompileTime)).contains("$LAMP.contact=nothing", "$LAMP.bulbs=none")
        assertThat(coveredBy("TwoLampsCase").getValue(CoverageTime.CompileTime)).contains("$PANEL.guarded=redefined").doesNotContain("$PANEL.guarded=not redefined")
    }

    @Test
    suspend fun `the feature contents of one instance are paired, those told from outside it too`() {
        val featurePairs = lamps.record("BurningCase", passing(), compileTime).coverage.case.featurePairs

        assertThat(featurePairs).contains(
            FeaturePair.of("$LAMP.contact=ClosedContact", "$LAMP.bulbs=several"),
            FeaturePair.of("$FUSE/held-by=Lamp.fuse", "$SENSOR.fuse/referred-by=several"),
            FeaturePair.of("$FUSE/held-by=Panel.fuse", "$SENSOR.fuse/referred-by=none"),
        )
        assertThat(featurePairs).doesNotContain(FeaturePair.of("$FUSE/held-by=Panel.fuse", "$SENSOR.fuse/referred-by=several"))
    }

    @Test
    suspend fun `the catalogue names files from the library's folder, and what cannot be measured`() {
        val library = lamps.record("BurningCase", passing(), compileTime).coverage.library

        assertThat(library.files.single().path).isEqualTo("nested/library.semantifyr")
        assertThat(
            library.elements.filter {
                it.notMeasured != null
            }.map {
                it.id
            },
        ).containsExactly("lamps::library::Contact", "lamps::library::Contact.isClosed", "$LAMP.neverCalled:1")
    }

    @Test
    suspend fun `an undecided round keeps what the rounds before it met`() {
        val portfolio = verdictThenRounds(
            VerificationVerdict.Failed,
            ::witnessWithoutBranches,
            {
                scriptedResult(VerificationVerdict.Inconclusive)
            },
        )

        val recorded = lamps.record("BurningCase", portfolio, verificationTime)

        assertThat(recorded.outcome.report.result.verdict).isEqualTo(VerificationVerdict.Failed)
        assertThat(recorded.coverage.case.covered.getValue(CoverageTime.VerificationTime)).contains("$LAMP.press", "$BULB.burn:1").doesNotContain("$BULB.burn:2")
        assertThat(recorded.coverage.case.unknown).contains("$BULB.burn:2", "$BULB.burn:1=branch 1").doesNotContain("$LAMP.press")
    }

    @Test
    suspend fun `a round that throws keeps the verdict and the earlier times`() {
        val portfolio = verdictThenRounds(
            VerificationVerdict.Passed,
            {
                error("broken")
            },
        )

        val recorded = lamps.record("BurningCase", portfolio, verificationTime)

        assertThat(portfolio.runs).isEqualTo(2)
        assertThat(recorded.outcome.report.result.verdict).isEqualTo(VerificationVerdict.Passed)
        assertThat(recorded.coverage.case.covered.getValue(CoverageTime.CompileTime)).contains("$LAMP.press")
        assertThat(recorded.coverage.case.unknown).contains("$LAMP.press")
    }

    @Test
    fun `a round that outlasts the time limit leaves its elements unknown`() = runTest {
        val portfolio = ScriptedPortfolio { run, _ ->
            if (run > 1) {
                delay(1.hours)
            }
            scriptedResult(VerificationVerdict.Failed)
        }

        val coverage = lamps.record("BurningCase", portfolio, verificationTime, timeout = 5.minutes).coverage

        assertThat(coverage.case.unknown).contains("$LAMP.press")
    }

    @Test
    suspend fun `a flagged compilation without time left leaves its elements unknown`() {
        val portfolio = passing()
        val roundRunner = RoundRunner(lamps.injector, portfolio, ExecutionEnvironment.Empty, Duration.ZERO, OptimizationConfig.ALL)
        val recording = CoverageRecording(lamps.injector, verificationTime, roundRunner)
        val verifier = CoverageRecordingVerifier(lamps.verifier(portfolio, null), lamps.injector.getInstance(LibraryCatalogueProvider::class.java), recording)

        val case = lamps.recorded(verifier.verify(lamps.case("BurningCase"))).coverage.case

        assertThat(portfolio.runs).isEqualTo(1)
        assertThat(case.unknown).contains("$LAMP.press", "$BULB.burn:1=branch 1")
    }

    @Test
    suspend fun `a compilation cut by the time limit leaves static coverage only`() {
        val recorded = lamps.record("BurningCase", passing(), verificationTime, timeout = 1.milliseconds)

        assertThat(recorded.outcome.report.result.verdict).isEqualTo(VerificationVerdict.Timeout)
        assertThat(recorded.coverage.case.covered.keys).containsExactly(CoverageTime.Static)
        assertThat(recorded.coverage.case.featurePairs).isNull()
    }

    @Test
    suspend fun `recording does not change the model the verdict is asked of`() {
        val serializer = lamps.injector.getInstance(ISerializer::class.java)
        val models = mutableListOf<String>()
        val portfolio = ScriptedPortfolio { _, request ->
            models += serializer.serialize(request.inlinedOxsts, SaveOptions.defaultOptions())
            scriptedResult(VerificationVerdict.Failed)
        }

        SmallLibrary(directory).run {
            verifier(portfolio, null).verify(case("BurningCase"))
        }
        lamps.record("BurningCase", portfolio)

        assertThat(models).hasSize(4)
        assertThat(models[1]).isEqualTo(models[0])
        assertThat(models[2]).isNotEqualTo(models[0])
    }

    @Test
    suspend fun `cases recorded side by side by one verifier do not mix`() {
        val names = listOf("BurningCase", "UnpluggedCase", "TwoLampsCase")
        val alone = names.associateWith {
            lamps.record(it, passing(), compileTime).coverage
        }
        val verifier = lamps.verifier(passing(), compileTime)

        val together = coroutineScope {
            names.map {
                async(Dispatchers.Default) {
                    // compilations of one context take turns
                    val case = SmallLibrary(directory.resolve(it), injector = lamps.injector).case(it)
                    it to lamps.recorded(verifier.verify(case)).coverage
                }
            }.awaitAll()
        }

        assertThat(together.toMap()).isEqualTo(alone)
    }
}
