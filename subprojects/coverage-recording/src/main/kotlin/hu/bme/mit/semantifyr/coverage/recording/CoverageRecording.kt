/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import com.google.inject.Injector
import hu.bme.mit.semantifyr.coverage.CaseCoverage
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.StepCoverage
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.VerificationCase
import java.nio.file.Path

class CoverageRecording(
    injector: Injector,
    private val configuration: CoverageConfiguration,
    private val roundRunner: RoundRunner,
) {
    private val staticReach = injector.getInstance(StaticReach::class.java)
    private val redefinitionHandler = injector.getInstance(RedefinitionHandler::class.java)
    private val domainMemberCollectionProvider = injector.getInstance(DomainMemberCollectionProvider::class.java)
    private val builtinSymbolResolver = injector.getInstance(BuiltinSymbolResolver::class.java)
    private val builtinAnnotationHandler = injector.getInstance(BuiltinAnnotationHandler::class.java)

    fun recorder(catalogue: LibraryCatalogue): CompilationRecorder? {
        if (configuration.upTo == CoverageTime.Static) {
            return null
        }
        return CompilationRecorder(catalogue, redefinitionHandler, domainMemberCollectionProvider)
    }

    suspend fun record(
        case: VerificationCase,
        catalogue: LibraryCatalogue,
        recorder: CompilationRecorder?,
        directory: Path,
        progress: ProgressContext,
    ): CaseCoverage {
        val static = CaseCoverage(
            name = case.qualifiedName,
            model = case.classDeclaration.eResource().uri.lastSegment(),
            covered = mapOf(CoverageTime.Static to staticReach.reachedBy(case.classDeclaration, catalogue)),
        )
        if (recorder == null || !recorder.isComplete) {
            return static
        }
        val compiled = static.copy(
            covered = static.covered + (CoverageTime.CompileTime to recorder.covered),
            featurePairs = recorder.featurePairs,
        )
        if (configuration.upTo != CoverageTime.VerificationTime) {
            return compiled
        }
        progress.reportProgress("Recording the coverage of ${case.qualifiedName}")
        val blocks = askBlocks(case, catalogue, directory, progress)
        val run = blocks?.met.orEmpty().flatten().toSet()
        val undecided = blocks?.undecided?.flatten()?.toSet() ?: flaggedElements(recorder, catalogue)
        val steps = if (configuration.recordsSteps) {
            askSteps(case, catalogue, directory, progress)
        } else {
            null
        }
        return compiled.copy(
            covered = compiled.covered + (CoverageTime.VerificationTime to run),
            unknown = undecided - run,
            steps = steps,
        )
    }

    private fun flaggedElements(recorder: CompilationRecorder, catalogue: LibraryCatalogue): Set<String> {
        val compiled = recorder.blocks.flatMap {
            it.elements
        }.toSet()
        val branches = catalogue.library.elements.filter {
            it.kind == ElementKind.Branch && it.decidedAt == CoverageTime.VerificationTime && it.owner in compiled
        }.map {
            it.id
        }
        return compiled + branches
    }

    private suspend fun askBlocks(
        case: VerificationCase,
        catalogue: LibraryCatalogue,
        directory: Path,
        progress: ProgressContext,
    ): FlagRounds<List<String>>? {
        val flags = BlockFlags(catalogue, builtinSymbolResolver)
        return askFlags(case, flags, directory.resolve("coverage-blocks"), progress)
    }

    private suspend fun askSteps(
        case: VerificationCase,
        catalogue: LibraryCatalogue,
        directory: Path,
        progress: ProgressContext,
    ): StepCoverage? {
        val flags = StepFlags(catalogue, builtinSymbolResolver, builtinAnnotationHandler, domainMemberCollectionProvider)
        return askFlags(case, flags, directory.resolve("coverage-steps"), progress)?.let {
            StepCoverage(it.goals, it.met, it.undecided)
        }
    }

    private suspend fun <K> askFlags(
        case: VerificationCase,
        flags: Flags<*, K>,
        directory: Path,
        progress: ProgressContext,
    ): FlagRounds<K>? {
        return roundRunner.run(case, flags, directory, progress) {
            FlagRounds(flags.goals())
        }
    }
}
