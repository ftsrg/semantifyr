/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common.options

import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.google.inject.Injector
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.VerificationOutcome

abstract class CaseRunOptionGroup(name: String) : OptionGroup(name) {
    open fun check() {
    }

    abstract fun verifierFactoryOver(injector: Injector, verifierFactory: SemantifyrVerifierFactory): SemantifyrVerifierFactory

    open fun remarkOn(outcome: VerificationOutcome): String? {
        return null
    }

    open fun exitCodeOf(caseExitCode: ExitCode): ExitCode {
        return caseExitCode
    }
}
