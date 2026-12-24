/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.lang.ide.server;

import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig;
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig;
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment;
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier;
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory;
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio;
import java.nio.file.Path;
import java.time.Duration;

public sealed interface VerificationSetup {

    record Ready(
            VerificationPortfolio portfolio,
            ExecutionEnvironment environment,
            Duration timeout,
            ArtifactConfig artifacts,
            Path outputDirectory,
            OptimizationConfig optimization)
            implements VerificationSetup {

        public SemantifyrVerifier verifier(SemantifyrVerifierFactory factory) {
            return factory.create(portfolio, environment, timeout, artifacts, outputDirectory, optimization);
        }
    }

    record UnknownPortfolio(String portfolioId) implements VerificationSetup {

        public String message() {
            return "Unknown portfolio '" + portfolioId + "'";
        }
    }
}
