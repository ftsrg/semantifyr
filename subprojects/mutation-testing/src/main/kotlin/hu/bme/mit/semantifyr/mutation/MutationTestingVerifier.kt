/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.mutation

import com.google.inject.Injector
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.coverage.CaseMutation
import hu.bme.mit.semantifyr.coverage.MUTATION_FILE_NAME
import hu.bme.mit.semantifyr.coverage.MutationFile
import hu.bme.mit.semantifyr.coverage.recording.CompilationRecorder
import hu.bme.mit.semantifyr.coverage.recording.LibraryCatalogueProvider
import hu.bme.mit.semantifyr.coverage.recording.RoundRunner
import hu.bme.mit.semantifyr.coverage.writeMutationFile
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler
import hu.bme.mit.semantifyr.verifier.ProgressContext
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifier
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierFactory
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.VerificationOutcome
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import java.nio.file.Path
import java.util.concurrent.ConcurrentHashMap
import kotlin.time.toKotlinDuration

class MutationConfiguration(
    val swapsNeighbors: Boolean = false,
    val asksEveryCase: Boolean = false,
)

// one factory serves one run, and a frontend may create a verifier for each case
class MutationTestingVerifierFactory(
    private val injector: Injector,
    private val configuration: MutationConfiguration,
    private val verifierFactory: SemantifyrVerifierFactory,
) : SemantifyrVerifierFactory(injector) {
    private val noticedInThisRun = ConcurrentHashMap.newKeySet<String>()

    override fun create(
        portfolio: VerificationPortfolio,
        environment: ExecutionEnvironment,
        timeout: java.time.Duration,
        artifactConfig: ArtifactConfig,
        outputDirectory: Path,
        optimizationConfig: OptimizationConfig,
    ): SemantifyrVerifier {
        val verifier = verifierFactory.create(portfolio, environment, timeout, artifactConfig, outputDirectory, optimizationConfig)
        val roundRunner = RoundRunner(injector, portfolio, environment, timeout.toKotlinDuration(), optimizationConfig)
        return MutationTestingVerifier(injector, configuration, verifier, roundRunner, noticedInThisRun)
    }
}

class MutationTestingVerifier(
    injector: Injector,
    private val configuration: MutationConfiguration,
    private val verifier: SemantifyrVerifier,
    private val roundRunner: RoundRunner,
    private val noticedInThisRun: MutableSet<String>,
) : SemantifyrVerifier by verifier {

    private val logger by loggerFactory()

    private val catalogueProvider = injector.getInstance(LibraryCatalogueProvider::class.java)
    private val mutantsProvider = injector.getInstance(LibraryMutantsProvider::class.java)
    private val redefinitionHandler = injector.getInstance(RedefinitionHandler::class.java)
    private val domainMemberCollectionProvider = injector.getInstance(DomainMemberCollectionProvider::class.java)
    private val builtinSymbolResolver = injector.getInstance(BuiltinSymbolResolver::class.java)

    override suspend fun verify(verificationCase: VerificationCase, progressContext: ProgressContext): VerificationOutcome {
        val catalogue = catalogueProvider.getCatalogue(verificationCase.classDeclaration.eResource().resourceSet)
        val recorder = CompilationRecorder(catalogue, redefinitionHandler, domainMemberCollectionProvider)
        val outcome = verifier.verify(verificationCase, progressContext, recorder)
        val result = outcome.report.result
        if (!result.isTrusted || !result.verdict.isDecisive) {
            logger.info { "[${verificationCase.qualifiedName}] is left out, since its own verdict is ${result.verdict}" }
            return outcome
        }
        val mutants = mutantsProvider.mutantsOf(catalogue, configuration.swapsNeighbors)
        val contained = mutants.filter {
            it.mutant.element in recorder.covered
        }
        val caseMutation = ask(verificationCase, contained, outcome, progressContext)
        if (!configuration.asksEveryCase) {
            noticedInThisRun += caseMutation.noticed
        }
        val path = outcome.reportPath.resolveSibling(MUTATION_FILE_NAME)
        val listed = mutants.map {
            it.mutant
        }
        writeMutationFile(path, MutationFile(catalogue.library.fingerprint, listed, caseMutation))
        logger.info { "[${verificationCase.qualifiedName}] wrote its mutants to $path" }
        return outcome
    }

    private suspend fun ask(
        case: VerificationCase,
        contained: List<SourceMutant>,
        outcome: VerificationOutcome,
        progress: ProgressContext,
    ): CaseMutation {
        val asked = contained.filterNot {
            it.mutant.id in noticedInThisRun
        }
        progress.reportProgress("Asking ${case.qualifiedName} about ${asked.size} mutants")
        val instrumenter = MutantInstrumenter(asked, builtinSymbolResolver)
        val rounds = roundRunner.run(case, instrumenter, outcome.reportPath.resolveSibling("mutants"), progress) {
            MutantRounds(it.inlinedOxsts, instrumenter.selector, instrumenter.selectorValues, outcome.report.result.verdict)
        }
        val askedIds = idsOf(asked)
        val notCompilable = if (rounds == null) {
            emptySet()
        } else {
            askedIds - instrumenter.selectorValues.keys
        }
        val noticed = rounds?.noticed.orEmpty()
        val unnoticed = rounds?.unnoticed.orEmpty()
        return CaseMutation(
            name = case.qualifiedName,
            model = case.classDeclaration.eResource().uri.lastSegment(),
            contained = idsOf(contained) - notCompilable,
            noticed = noticed,
            unnoticed = unnoticed,
            undecided = askedIds - noticed - unnoticed - notCompilable,
            notCompilable = notCompilable,
        )
    }

    private fun idsOf(mutants: List<SourceMutant>): Set<String> {
        return mutants.map {
            it.mutant.id
        }.toSet()
    }
}
