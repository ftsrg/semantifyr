/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server.wire;

import static org.assertj.core.api.Assertions.assertThat;

import hu.bme.mit.semantifyr.backend.VerificationVerdict;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsFactory;
import hu.bme.mit.semantifyr.verifier.ReportKind;
import hu.bme.mit.semantifyr.verifier.TestFakesKt;
import hu.bme.mit.semantifyr.verifier.VerificationMetrics;
import hu.bme.mit.semantifyr.verifier.VerificationOutcome;
import hu.bme.mit.semantifyr.verifier.VerificationWitness;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class WireTypesTest {

    @Test
    void theStatusOfAResultWithoutAReportIsTheOneTheServerSet() {
        assertThat(VerificationCaseResult.errored("backend crashed", "smart").outcomeStatus())
                .isEqualTo(VerificationStatus.ERRORED);
        assertThat(VerificationCaseResult.timedOut("too slow", "smart").outcomeStatus())
                .isEqualTo(VerificationStatus.TIMEOUT);
        assertThat(VerificationCaseResult.cancelled("stopped", "smart").outcomeStatus())
                .isEqualTo(VerificationStatus.CANCELLED);
    }

    @Test
    void aResultFromAnOutcomeCarriesTheReportAndTheUrisOfItsFiles(@TempDir Path directory) {
        var report = TestFakesKt.fakeVerificationReport(
                VerificationVerdict.Failed, "theta", ReportKind.Run, new VerificationMetrics(), null);
        var witness = new VerificationWitness(
                OxstsFactory.eINSTANCE.createInlinedOxsts(), directory.resolve("witness.semantifyr"));
        var outcome = new VerificationOutcome(report, directory.resolve("report.json"), witness);

        var result = VerificationCaseResult.fromOutcome(outcome, directory.resolve("trace.get"));

        assertThat(result.report()).isSameAs(report);
        assertThat(result.status()).isNull();
        assertThat(result.witnessUri())
                .isEqualTo(directory.resolve("witness.semantifyr").toUri().toString());
        assertThat(result.traceUri())
                .isEqualTo(directory.resolve("trace.get").toUri().toString());
        assertThat(result.outcomeStatus()).isEqualTo(VerificationStatus.FAILED);
    }

    @Test
    void aResultWithoutATraceHasNoTraceUri(@TempDir Path directory) {
        var report = TestFakesKt.fakeVerificationReport(
                VerificationVerdict.Passed, "theta", ReportKind.Run, new VerificationMetrics(), null);
        var outcome = new VerificationOutcome(report, directory.resolve("report.json"), null);

        var result = VerificationCaseResult.fromOutcome(outcome, null);

        assertThat(result.traceUri()).isNull();
    }

    @ParameterizedTest
    @CsvSource({
        "Passed, passed",
        "Failed, failed",
        "Inconclusive, inconclusive",
        "Timeout, timeout",
        "NotSupported, not_supported",
        "Errored, errored",
    })
    void everyVerdictHasItsVerificationStatus(VerificationVerdict verdict, String status) {
        assertThat(VerificationStatus.of(verdict)).isEqualTo(status);
    }

    @ParameterizedTest
    @CsvSource({
        "Passed, valid",
        "Failed, invalid",
        "Inconclusive, inconclusive",
        "Timeout, inconclusive",
        "NotSupported, inconclusive",
        "Errored, errored",
    })
    void everyVerdictHasItsWitnessValidationStatus(VerificationVerdict verdict, String status) {
        assertThat(WitnessValidationStatus.of(verdict)).isEqualTo(status);
    }

    @Test
    void aValidationFromAnOutcomeTakesItsMessageAndStatusFromTheReport(@TempDir Path directory) {
        var report = TestFakesKt.fakeVerificationReport(
                VerificationVerdict.Failed, "theta", ReportKind.Recheck, new VerificationMetrics(), null);
        var outcome = new VerificationOutcome(report, directory.resolve("report.json"), null);

        var result = WitnessValidationResult.fromOutcome(outcome, "smart");

        assertThat(result.status()).isEqualTo(WitnessValidationStatus.INVALID);
        assertThat(result.message()).isEqualTo(report.getResult().getMessage());
        assertThat(result.portfolioId()).isEqualTo("smart");
        assertThat(result.report()).isSameAs(report);
    }
}
