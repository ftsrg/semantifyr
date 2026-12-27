/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.verifier

import com.google.inject.Injector
import com.google.inject.assistedinject.Assisted
import com.google.inject.assistedinject.AssistedInject
import hu.bme.mit.semantifyr.backend.BackendUnsupportedException
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationMetadata
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backend.witness.InlinedWitness
import hu.bme.mit.semantifyr.compiler.LocatedDiagnostic
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.context.FlattenedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.executor.AvailabilityReport
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.logging.mdcContextWith
import hu.bme.mit.semantifyr.logging.warn
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.verifier.caseDirectory
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import hu.bme.mit.semantifyr.verifier.portfolio.LimitedConcurrencyGate
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import hu.bme.mit.semantifyr.verifier.witness.ClassWitnessBackAnnotator
import hu.bme.mit.semantifyr.verifier.witness.ClassWitnessTransformer
import hu.bme.mit.semantifyr.verifier.witness.ReportTraceTransformer
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.eclipse.emf.ecore.util.EcoreUtil
import java.io.IOException
import java.nio.file.Path
import java.util.Collections
import java.util.IdentityHashMap
import kotlin.coroutines.cancellation.CancellationException
import kotlin.io.path.createDirectories
import kotlin.time.Clock
import kotlin.time.Duration
import kotlin.time.Duration.Companion.milliseconds
import kotlin.time.Instant
import kotlin.time.TimeSource.Monotonic.ValueTimeMark
import kotlin.time.TimeSource.Monotonic.markNow
import kotlin.time.measureTimedValue

private val CANCEL_POLL_INTERVAL = 250.milliseconds

class SemantifyrVerifierConfiguration(
    val injector: Injector,
    val portfolio: VerificationPortfolio,
    val artifactConfiguration: ArtifactConfig,
    val outputDirectory: Path,
    val environment: ExecutionEnvironment,
    val timeout: Duration,
    val maxConcurrency: Int,
    val optimizationConfiguration: OptimizationConfig,
)

class SemantifyrVerifierImpl @AssistedInject constructor(
    @param:Assisted private val semantifyrVerifierConfiguration: SemantifyrVerifierConfiguration,
    private val classWitnessTransformer: ClassWitnessTransformer,
    private val classWitnessBackAnnotator: ClassWitnessBackAnnotator,
    private val reportTraceTransformer: ReportTraceTransformer,
    private val trivialVerifier: TrivialVerifier,
    private val verificationArtifactWriter: VerificationArtifactWriter,
    private val verificationCaseDiscoverer: VerificationCaseDiscoverer,
    private val semantifyrLoader: SemantifyrLoader,
    private val oxstsQualifiedNameProvider: OxstsQualifiedNameProvider,
) : SemantifyrVerifier {

    private val compiler = SemantifyrCompiler(
        semantifyrVerifierConfiguration.injector,
        semantifyrVerifierConfiguration.artifactConfiguration,
        semantifyrVerifierConfiguration.optimizationConfiguration,
    )

    private val logger by loggerFactory()

    private val gate = LimitedConcurrencyGate(
        semantifyrVerifierConfiguration.maxConcurrency,
    )

    override suspend fun verify(verificationCase: VerificationCase, progressContext: ProgressContext): VerificationOutcome {
        return withContext(mdcContextWith("case" to verificationCase.qualifiedName)) {
            val deadline = markNow() + semantifyrVerifierConfiguration.timeout
            progressContext.reportProgress("Compiling ${verificationCase.qualifiedName}")
            logger.info { "Compiling '${verificationCase.qualifiedName}'" }
            val caseDirectory = prepareDirectory(caseDirectoryFor(verificationCase))
            compileAndVerify(verificationCase, ReportKind.Run, caseDirectory, progressContext, deadline) {
                compiler.compile(verificationCase.classDeclaration, caseDirectory)
            }
        }
    }

    override suspend fun verify(inlinedOxsts: InlinedOxsts, progressContext: ProgressContext): VerificationOutcome {
        val case = verificationCaseDiscoverer.caseOf(inlinedOxsts.classDeclaration)
        return withContext(mdcContextWith("case" to case.qualifiedName)) {
            val deadline = markNow() + semantifyrVerifierConfiguration.timeout
            progressContext.reportProgress("Compiling ${case.qualifiedName}")
            logger.info { "Compiling inlined of '${case.qualifiedName}'" }
            val validationDirectory = prepareDirectory(caseDirectoryFor(case).resolve("validation"))
            val clone = semantifyrLoader.fromResourceSet(inlinedOxsts.eResource().resourceSet, emptyMap())
                .resourceSet
                .getEObject(EcoreUtil.getURI(inlinedOxsts), true) as InlinedOxsts
            compileAndVerify(case, ReportKind.Recheck, validationDirectory, progressContext, deadline) {
                compiler.compile(clone, validationDirectory)
            }
        }
    }

    private suspend fun compileAndVerify(
        case: VerificationCase,
        kind: ReportKind,
        caseDirectory: Path,
        progress: ProgressContext,
        deadline: ValueTimeMark,
        compile: () -> FlattenedCompilationContext,
    ): VerificationOutcome {
        val compilationMark = markNow()
        val compilation = try {
            runInTimeout(progress, deadline) {
                runInterruptible {
                    compile()
                }
            }
        } catch (exception: Exception) {
            if (exception is CancellationException && exception !is TimeoutCancellationException) {
                throw exception
            }
            // an interrupt can also surface as an I/O failure, from a file the compilation was writing
            if (exception !is TimeoutCancellationException && !deadline.hasPassedNow()) {
                throw exception as? LocatedDiagnosticException ?: CompilationFailedException(exception)
            }
            logger.info {
                "Compilation of '${case.qualifiedName}' timed out after ${semantifyrVerifierConfiguration.timeout}"
            }
            val result = VerificationResult(
                metadata = VerificationMetadata(backendId = null, startedAt = Clock.System.now()),
                verdict = VerificationVerdict.Timeout,
                metrics = VerificationMetrics(
                    verifier = VerifierMetrics(compilationDuration = compilationMark.elapsedNow()),
                ),
                message = "Timeout (${semantifyrVerifierConfiguration.timeout}) exceeded while compiling.",
            )
            return writeArtifacts(case, kind, caseDirectory, result, emptyList(), null)
        }
        return verifyCompilation(compilation, case, kind, caseDirectory, progress, deadline)
    }

    private suspend fun verifyCompilation(
        compilation: FlattenedCompilationContext,
        case: VerificationCase,
        kind: ReportKind,
        caseDirectory: Path,
        progress: ProgressContext,
        deadline: ValueTimeMark,
    ): VerificationOutcome {
        val qualifiedName = case.qualifiedName
        val startedAt = Clock.System.now()
        logger.info { "Verifying case '$qualifiedName' with portfolio '${semantifyrVerifierConfiguration.portfolio.id}' (timeout=${semantifyrVerifierConfiguration.timeout})" }

        val witnessReadBack = WitnessReadBack(compilation, qualifiedName)
        val portfolioMark = markNow()
        val (backendResult, portfolioDuration) = try {
            runInTimeout(progress, deadline) {
                runBackend(compilation, caseDirectory, startedAt, progress, deadline, witnessReadBack)
            }
        } catch (_: TimeoutCancellationException) {
            logger.info { "Verification of '$qualifiedName' timed out after ${semantifyrVerifierConfiguration.timeout}" }
            BackendOutcomeWithDuration(
                BackendVerificationResult(
                    metadata = VerificationMetadata(backendId = null, startedAt = startedAt),
                    verdict = VerificationVerdict.Timeout,
                    message = "Timeout (${semantifyrVerifierConfiguration.timeout}) exceeded.",
                ),
                portfolioMark.elapsedNow(),
            )
        } catch (exception: CancellationException) {
            logger.info { "Verification of '$qualifiedName' cancelled" }
            throw exception
        } catch (exception: BackendUnsupportedException) {
            logger.info(exception) { "Verification of '$qualifiedName' not supported by '${semantifyrVerifierConfiguration.portfolio.id}'." }
            BackendOutcomeWithDuration(
                BackendVerificationResult(
                    metadata = VerificationMetadata(backendId = null, startedAt = startedAt),
                    verdict = VerificationVerdict.NotSupported,
                    message = exception.message?.takeIf { it.isNotBlank() } ?: exception::class.simpleName,
                ),
                portfolioMark.elapsedNow(),
            )
        } catch (exception: Exception) {
            logger.warn(exception) { "Verification of '$qualifiedName' errored." }
            BackendOutcomeWithDuration(
                BackendVerificationResult(
                    metadata = VerificationMetadata(backendId = null, startedAt = startedAt),
                    verdict = VerificationVerdict.Errored,
                    message = exception.message?.takeIf { it.isNotBlank() } ?: exception::class.simpleName,
                ),
                portfolioMark.elapsedNow(),
            )
        }

        val backAnnotationMark = markNow()
        val (outcome, backAnnotation, verifierBackAnnotationDuration) = try {
            val readBackResult = runInTimeout(progress, deadline) {
                witnessReadBack.readBack(backendResult)
            }
            val backAnnotation = witnessReadBack.of(readBackResult)
            BackAnnotationOutcome(readBackResult, backAnnotation, backAnnotation?.duration ?: Duration.ZERO)
        } catch (_: TimeoutCancellationException) {
            logger.info {
                "Back-annotation of '$qualifiedName' timed out after ${semantifyrVerifierConfiguration.timeout}"
            }
            val timedOut = backendResult.copy(
                verdict = VerificationVerdict.Timeout,
                isTrusted = false,
                inlinedWitness = null,
                message = "Timeout (${semantifyrVerifierConfiguration.timeout}) exceeded while back-annotating the witness of ${backendResult.metadata.backendId}'s ${backendResult.verdict} verdict.",
            )
            BackAnnotationOutcome(timedOut, null, backAnnotationMark.elapsedNow())
        }

        val totalDuration = (Clock.System.now() - startedAt)

        val result = VerificationResult(
            metadata = outcome.metadata.copy(startedAt = startedAt),
            verdict = outcome.verdict,
            soundness = outcome.soundness,
            isTrusted = outcome.isTrusted,
            metrics = VerificationMetrics(
                totalDuration = totalDuration,
                backend = backendResult.metrics.takeIf { backendResult.metadata.backendId != null },
                verifier = VerifierMetrics(
                    compilationDuration = compilation.compilationMetrics.unfoldingDuration,
                    compilation = compilation.compilationMetrics,
                    backAnnotationDuration = verifierBackAnnotationDuration,
                    portfolioDuration = portfolioDuration,
                ),
            ),
            message = outcome.message,
        )

        logger.info { "Case '$qualifiedName' -> ${result.verdict} in $totalDuration - ${result.message ?: "no message"}" }

        return writeArtifacts(case, kind, caseDirectory, result, compilation.warnings, backAnnotation)
    }

    private fun writeArtifacts(
        case: VerificationCase,
        kind: ReportKind,
        caseDirectory: Path,
        result: VerificationResult,
        warnings: List<LocatedDiagnostic>,
        backAnnotation: BackAnnotation?,
    ): VerificationOutcome {
        val report = VerificationReport(
            kind = kind,
            verificationCase = case.qualifiedName,
            portfolioId = semantifyrVerifierConfiguration.portfolio.id,
            optimization = semantifyrVerifierConfiguration.optimizationConfiguration,
            timeout = semantifyrVerifierConfiguration.timeout,
            result = result,
            warnings = warnings.map {
                ReportWarning.of(it, oxstsQualifiedNameProvider)
            },
            trace = backAnnotation?.reportTrace,
        )
        val reportPath = verificationArtifactWriter.writeReport(caseDirectory, report)
        return VerificationOutcome(
            report,
            reportPath,
            backAnnotation?.let {
                writeWitness(it.witness, caseDirectory, case.qualifiedName)
            },
        )
    }

    // a witness that cannot be written keeps its verdict
    private fun writeWitness(
        model: InlinedOxsts,
        caseDirectory: Path,
        qualifiedName: String,
    ): VerificationWitness? {
        try {
            return VerificationWitness(model, verificationArtifactWriter.writeWitness(model, caseDirectory, qualifiedName))
        } catch (exception: IOException) {
            logger.warn(exception) { "[$qualifiedName] failed to write the witness" }
        }
        return null
    }

    private suspend fun runBackend(
        compilation: FlattenedCompilationContext,
        caseDirectory: Path,
        startedAt: Instant,
        progress: ProgressContext,
        deadline: ValueTimeMark,
        witnessReadBack: WitnessReadBack,
    ): BackendOutcomeWithDuration {
        val inlinedOxsts = compilation.inlinedOxsts

        if (trivialVerifier.isTriviallyVerifiable(inlinedOxsts)) {
            return BackendOutcomeWithDuration(
                trivialVerifier.verifyTrivially(inlinedOxsts, startedAt),
                Duration.ZERO,
            )
        }

        val availability = semantifyrVerifierConfiguration.portfolio.availability(semantifyrVerifierConfiguration.environment)
        if (availability is AvailabilityReport.Unavailable) {
            return BackendOutcomeWithDuration(
                BackendVerificationResult(
                    metadata = VerificationMetadata(backendId = null, startedAt = startedAt),
                    verdict = VerificationVerdict.Inconclusive,
                    message = (listOf(availability.reason) + availability.hints).joinToString("\n"),
                ),
                Duration.ZERO,
            )
        }

        val request = BackendVerificationRequest(
            inlinedOxsts = inlinedOxsts,
            artifactOutputPath = caseDirectory,
            flatteningInfo = compilation.flatteningInfo,
            transitionCallTraces = compilation.transitionCallTraces,
            timeout = deadline - markNow(),
        )

        val (result, duration) = measureTimedValue {
            semantifyrVerifierConfiguration.portfolio.verify(semantifyrVerifierConfiguration.injector, request, gate, semantifyrVerifierConfiguration.environment, progress) {
                witnessReadBack.readBack(it)
            }
        }
        return BackendOutcomeWithDuration(result, duration)
    }

    private inner class WitnessReadBack(
        private val compilation: FlattenedCompilationContext,
        private val qualifiedName: String,
    ) {
        private val backAnnotations = Collections.synchronizedMap(IdentityHashMap<InlinedWitness, BackAnnotation>())

        fun of(result: BackendVerificationResult): BackAnnotation? {
            return result.inlinedWitness?.let {
                backAnnotations[it]
            }
        }

        suspend fun readBack(result: BackendVerificationResult): BackendVerificationResult {
            val witness = result.inlinedWitness
            if (witness == null || backAnnotations.containsKey(witness)) {
                return result
            }
            try {
                backAnnotations[witness] = runInterruptible {
                    backAnnotate(witness, result)
                }
                return result
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: RuntimeException) {
                logger.warn(exception) { "[$qualifiedName] the witness of ${result.metadata.backendId} could not be read back" }
                return result.copy(
                    verdict = VerificationVerdict.Errored,
                    isTrusted = false,
                    inlinedWitness = null,
                    message = "The witness of ${result.metadata.backendId}'s ${result.verdict} verdict could not be read back: ${exception.message ?: exception::class.simpleName}",
                )
            }
        }

        private fun backAnnotate(witness: InlinedWitness, result: BackendVerificationResult): BackAnnotation {
            logger.info { "[$qualifiedName] back-annotating witness from ${result.metadata.backendId ?: "?"}" }
            val mark = markNow()
            val classWitness = classWitnessTransformer.transform(witness, compilation)
            val reportTrace = reportTraceTransformer.transform(classWitness, compilation)
            val backAnnotatedModel = classWitnessBackAnnotator.createWitnessInlinedOxsts(
                reportTrace,
                compilation,
                result.verdict,
            )
            val duration = mark.elapsedNow()
            logger.info { "[$qualifiedName] back-annotation completed in $duration" }
            return BackAnnotation(backAnnotatedModel, reportTrace, duration)
        }
    }

    private suspend inline fun <T> runInTimeout(
        progress: ProgressContext,
        deadline: ValueTimeMark,
        crossinline block: suspend () -> T,
    ): T = coroutineScope {
        val mainWork = async {
            withTimeout(deadline - markNow()) {
                block()
            }
        }
        val cancelPoller = launch {
            while (isActive) {
                delay(CANCEL_POLL_INTERVAL)
                try {
                    progress.checkIsCancelled()
                } catch (cancellation: CancellationException) {
                    mainWork.cancel(cancellation)
                    return@launch
                }
            }
        }
        try {
            mainWork.await()
        } finally {
            cancelPoller.cancel()
        }
    }

    private fun caseDirectoryFor(case: VerificationCase): Path {
        return caseDirectory(semantifyrVerifierConfiguration.outputDirectory, case)
    }

    private fun prepareDirectory(directory: Path): Path {
        if (directory.toFile().exists()) {
            directory.toFile().deleteRecursively()
        }
        directory.createDirectories()
        return directory
    }

    private data class BackendOutcomeWithDuration(
        val result: BackendVerificationResult,
        val portfolioDuration: Duration,
    )

    private class BackAnnotation(
        val witness: InlinedOxsts,
        val reportTrace: ReportTrace,
        val duration: Duration,
    )

    private data class BackAnnotationOutcome(
        val result: BackendVerificationResult,
        val backAnnotation: BackAnnotation?,
        val backAnnotationDuration: Duration,
    )

    interface Factory {
        fun create(
            configuration: SemantifyrVerifierConfiguration,
        ): SemantifyrVerifierImpl
    }

}
