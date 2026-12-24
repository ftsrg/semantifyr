/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.mutation

import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.coverage.MUTATION_FILE_NAME
import hu.bme.mit.semantifyr.coverage.MutationFile
import hu.bme.mit.semantifyr.coverage.readMutationFile
import hu.bme.mit.semantifyr.coverage.recording.SmallLibrary
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.time.Duration.Companion.minutes
import kotlin.time.toJavaDuration

fun gates(directory: Path): SmallLibrary {
    return SmallLibrary(directory, "gates")
}

fun SmallLibrary.mutatingVerifier(
    portfolio: VerificationPortfolio,
    directory: Path,
    configuration: MutationConfiguration = MutationConfiguration(),
    factory: SemantifyrVerifierFactory = MutationTestingVerifierFactory(injector, configuration, SemantifyrVerifierFactory(injector)),
): SemantifyrVerifier {
    return factory.create(
        portfolio,
        ExecutionEnvironment.Empty,
        5.minutes.toJavaDuration(),
        ArtifactConfig.NONE,
        directory.resolve("output"),
        OptimizationConfig.ALL,
    )
}

fun mutationFileOrNull(outcome: VerificationOutcome): MutationFile? {
    val path = outcome.reportPath.resolveSibling(MUTATION_FILE_NAME)
    return if (path.exists()) {
        readMutationFile(path)
    } else {
        null
    }
}
