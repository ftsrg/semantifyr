/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common.options

import com.github.ajalt.clikt.parameters.groups.OptionGroup
import com.github.ajalt.clikt.parameters.options.flag
import com.github.ajalt.clikt.parameters.options.help
import com.github.ajalt.clikt.parameters.options.option
import com.github.ajalt.clikt.parameters.types.choice
import com.google.inject.Injector
import hu.bme.mit.semantifyr.cli.common.CommandExit
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.recording.CoverageConfiguration
import hu.bme.mit.semantifyr.coverage.recording.CoverageRecordingVerifierFactory
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory

class CoverageOptionGroup : OptionGroup("Coverage options") {
    private val upTo by option("--coverage")
        .choice(
            "static" to CoverageTime.Static,
            "compile-time" to CoverageTime.CompileTime,
            "verification-time" to CoverageTime.VerificationTime,
        )
        .help("Record what each case covers of the library, up to this time, in a coverage.json beside its report. The verdict stays the same; verification-time runs the backends again, for at most the timeout once more.")

    private val steps by option("--coverage-steps")
        .flag()
        .help("With --coverage verification-time, also record which blocks run in one step after another, for at most the timeout once more.")

    fun check() {
        if (steps && upTo != CoverageTime.VerificationTime) {
            throw CommandExit(ExitCode.Usage, "--coverage-steps needs --coverage verification-time.")
        }
    }

    fun recordingWith(injector: Injector, verifierFactory: SemantifyrVerifierFactory): SemantifyrVerifierFactory {
        val time = upTo ?: return verifierFactory
        return CoverageRecordingVerifierFactory(injector, CoverageConfiguration(time, steps))
    }
}
