/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common.options

import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.google.inject.Injector
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.coverage.MUTATION_FILE_NAME
import hu.bme.mit.semantifyr.coverage.readMutationFile
import hu.bme.mit.semantifyr.mutation.MutationConfiguration
import hu.bme.mit.semantifyr.mutation.MutationTestingVerifierFactory
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import kotlin.io.path.exists

class MutationOptionGroup : CaseRunOptionGroup("Mutation options") {
    private val keepsNoticed by option("--keep-noticed")
        .flag()
        .help("Ask every case about all the mutants it contains, also about those an earlier case has noticed.")

    private val swapsNeighbors by option("--swaps")
        .flag()
        .help("Also swap neighboring operations. Many of these mutants cannot be noticed, since the order makes no difference.")

    override fun verifierFactoryOver(injector: Injector, verifierFactory: SemantifyrVerifierFactory): SemantifyrVerifierFactory {
        return MutationTestingVerifierFactory(injector, MutationConfiguration(swapsNeighbors, keepsNoticed), verifierFactory)
    }

    override fun remarkOn(outcome: VerificationOutcome): String {
        val path = outcome.reportPath.resolveSibling(MUTATION_FILE_NAME)
        if (!path.exists()) {
            return "mutants: none asked, since the case itself is not decided"
        }
        val case = readMutationFile(path).case
        return "mutants: ${case.noticed.size} noticed, ${case.unnoticed.size} not noticed, ${case.undecided.size} undecided"
    }

    // a property that does not hold can notice mutants as well as one that holds
    override fun exitCodeOf(caseExitCode: ExitCode): ExitCode {
        return if (caseExitCode == ExitCode.Failed) {
            ExitCode.Success
        } else {
            caseExitCode
        }
    }
}
