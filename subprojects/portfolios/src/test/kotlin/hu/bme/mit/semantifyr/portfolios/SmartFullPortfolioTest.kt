/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import com.google.inject.Injector
import hu.bme.mit.semantifyr.backend.SoundnessDirection
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backend.execution.AvailabilityReport
import hu.bme.mit.semantifyr.backend.execution.ExecutionEnvironment
import hu.bme.mit.semantifyr.backends.uppaal.verification.UppaalConfig
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.portfolio.LimitedConcurrencyGate
import kotlinx.coroutines.test.runTest
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.mockito.Mockito.mock
import java.nio.file.Path

class SmartFullPortfolioTest {

    private val gate = LimitedConcurrencyGate(4)
    private val parentInjector = mock(Injector::class.java)

    @Test
    suspend fun `all-passing backends produce a Passed verdict`(
        @TempDir output: Path,
    ) {
        val portfolio = SmartFullPortfolio(
            theta = PassingBackend("theta"),
            uppaal = PassingBackend("uppaal"),
            nuxmv = PassingBackend("nuxmv"),
            spin = PassingBackend("spin"),
        )

        val result = portfolio.verify(parentInjector, stubRequest(output), gate, ExecutionEnvironment.Empty, ProgressContext.Silent, noReadBack)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Passed)
    }

    @Test
    suspend fun `every backend Failed yields a Failed verdict`(
        @TempDir output: Path,
    ) {
        val portfolio = SmartFullPortfolio(
            theta = FailingBackend("theta"),
            uppaal = FailingBackend("uppaal"),
            nuxmv = FailingBackend("nuxmv"),
            spin = FailingBackend("spin"),
        )

        val result = portfolio.verify(parentInjector, stubRequest(output), gate, ExecutionEnvironment.Empty, ProgressContext.Silent, noReadBack)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Failed)
    }

    @Test
    suspend fun `a Passed invariant from an under-approximating leg does not decide the case`(
        @TempDir output: Path,
    ) {
        val portfolio = SmartFullPortfolio(
            theta = SlowBackend("theta", delayMillis = 200, verdict = VerificationVerdict.Failed),
            uppaal = NotSupportedBackend("uppaal"),
            nuxmv = NotSupportedBackend("nuxmv"),
            spin = PassingBackend("spin"),
        )

        val result = portfolio.verify(parentInjector, stubRequest(output), gate, ExecutionEnvironment.Empty, ProgressContext.Silent, noReadBack)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Failed)
        assertThat(result.metadata.backendId).isEqualTo("theta")
    }

    @Test
    suspend fun `a nuXmv leg decides when no other leg can`(
        @TempDir output: Path,
    ) {
        val portfolio = SmartFullPortfolio(
            theta = NotSupportedBackend("theta"),
            uppaal = NotSupportedBackend("uppaal"),
            nuxmv = PassingBackend("nuxmv"),
            spin = NotSupportedBackend("spin"),
        )

        val result = portfolio.verify(parentInjector, stubRequest(output), gate, ExecutionEnvironment.Empty, ProgressContext.Silent, noReadBack)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Passed)
        assertThat(result.metadata.backendId).isEqualTo("nuxmv")
    }

    @Test
    suspend fun `an under-approximating leg that reaches the target decides a reachability property`(
        @TempDir output: Path,
    ) {
        val portfolio = SmartFullPortfolio(
            theta = NotSupportedBackend("theta"),
            uppaal = NotSupportedBackend("uppaal"),
            nuxmv = NotSupportedBackend("nuxmv"),
            spin = PassingBackend("spin"),
        )

        val result = portfolio.verify(parentInjector, stubRequest(output, OxstsFactory.createEF()), gate, ExecutionEnvironment.Empty, ProgressContext.Silent, noReadBack)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Passed)
        assertThat(result.metadata.backendId).isEqualTo("spin")
    }

    @Test
    suspend fun `untrusted verdicts alone yield Inconclusive naming every leg`(
        @TempDir output: Path,
    ) {
        val portfolio = SmartFullPortfolio(
            theta = NotSupportedBackend("theta"),
            uppaal = NotSupportedBackend("uppaal"),
            nuxmv = NotSupportedBackend("nuxmv"),
            spin = PassingBackend("spin"),
        )

        val result = portfolio.verify(parentInjector, stubRequest(output), gate, ExecutionEnvironment.Empty, ProgressContext.Silent, noReadBack)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Inconclusive)
        assertThat(result.message).contains("spin:safe-dfs=Passed (not trusted, UnderApproximating)", "uppaal:over-approximation=NotSupported", "theta:cegar-expl=NotSupported")
    }

    @Test
    suspend fun `a Passed invariant from Uppaal's over-approximation decides the case`(
        @TempDir output: Path,
    ) {
        val portfolio = SmartFullPortfolio(
            theta = NotSupportedBackend("theta"),
            uppaal = PassingBackend("uppaal"),
            nuxmv = NotSupportedBackend("nuxmv"),
            spin = PassingBackend("spin"),
        )

        val result = portfolio.verify(parentInjector, stubRequest(output), gate, ExecutionEnvironment.Empty, ProgressContext.Silent, noReadBack)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Passed)
        assertThat(result.soundness).isEqualTo(SoundnessDirection.OverApproximating)
    }

    @Test
    suspend fun `no available backends yields Inconclusive naming why each cannot run`(
        @TempDir output: Path,
    ) {
        val portfolio = SmartFullPortfolio(
            theta = PassingBackend("theta", UnavailableKey),
            uppaal = PassingBackend("uppaal", UnavailableKey),
            nuxmv = PassingBackend("nuxmv", UnavailableKey),
            spin = PassingBackend("spin", OtherUnavailableKey),
        )

        val result = portfolio.verify(parentInjector, stubRequest(output), gate, ExecutionEnvironment.Empty, ProgressContext.Silent, noReadBack)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Inconclusive)
        assertThat(result.message).contains("fake is not on PATH", "other-fake -V exited with code 1")
        assertThat((portfolio.availability() as AvailabilityReport.Unavailable).hints).containsExactly("Install the other fake.")
    }

    @Test
    fun `a trusted answer cancels the legs still running`(@TempDir output: Path) = runTest {
        val slowUppaal = SlowBackend<UppaalConfig>("uppaal")
        val portfolio = SmartFullPortfolio(
            theta = SlowBackend("theta", delayMillis = 1_000),
            uppaal = slowUppaal,
            nuxmv = SlowBackend("nuxmv", delayMillis = 1_000),
            spin = SlowBackend("spin", delayMillis = 1_000),
        )

        val result = portfolio.verify(parentInjector, stubRequest(output), LimitedConcurrencyGate(maxConcurrency = 16), ExecutionEnvironment.Empty, ProgressContext.Silent, noReadBack)

        assertThat(result.verdict).isEqualTo(VerificationVerdict.Passed)
        assertThat(slowUppaal.invocations.get()).isEqualTo(2)
        assertThat(slowUppaal.cancellations.get()).isEqualTo(2)
    }
}
