/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.spin.verification

import com.google.inject.AbstractModule
import com.google.inject.Injector
import com.google.inject.assistedinject.Assisted
import com.google.inject.assistedinject.AssistedInject
import com.google.inject.assistedinject.FactoryModuleBuilder
import hu.bme.mit.semantifyr.backend.BackendCapabilityChecker
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.EncodedModel
import hu.bme.mit.semantifyr.backend.VerificationBackend
import hu.bme.mit.semantifyr.backend.VerificationContext
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backend.scopes.VerificationScope
import hu.bme.mit.semantifyr.backend.scopes.VerificationScoped
import hu.bme.mit.semantifyr.backend.scopes.withVerificationScope
import hu.bme.mit.semantifyr.backend.witness.InlinedWitness
import hu.bme.mit.semantifyr.backend.witness.WitnessFailedException
import hu.bme.mit.semantifyr.backends.spin.artifacts.SpinArtifactManager
import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutionSpecification
import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutor
import hu.bme.mit.semantifyr.backends.spin.executor.SpinExecutorKey
import hu.bme.mit.semantifyr.backends.spin.executor.SpinReplaySpecification
import hu.bme.mit.semantifyr.backends.spin.trace.SpinInlinedOxstsWitnessTransformer
import hu.bme.mit.semantifyr.backends.spin.trace.SpinLogVerdictParser
import hu.bme.mit.semantifyr.backends.spin.trace.SpinTraceParser
import hu.bme.mit.semantifyr.backends.spin.trace.SpinVerdict
import hu.bme.mit.semantifyr.backends.spin.transformation.SpinArtifacts
import hu.bme.mit.semantifyr.backends.spin.transformation.SpinCapabilityChecker
import hu.bme.mit.semantifyr.backends.spin.transformation.SpinModelTransformer
import hu.bme.mit.semantifyr.backends.spin.transformation.SpinOperationVisitor
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.warn
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File

class SpinBackend : VerificationBackend<SpinConfig>() {
    override val id = "spin"
    override val displayName = "Spin"
    override val executorKey = SpinExecutorKey

    override suspend fun verify(
        parentInjector: Injector,
        config: SpinConfig,
        request: BackendVerificationRequest,
        environment: ExecutionEnvironment,
    ): BackendVerificationResult {
        val executor = environment[SpinExecutorKey]
        logger.info { "[spin:${config.id}] dispatching via ${executor::class.simpleName}" }

        val injector = parentInjector.createChildInjector(SpinBackendModule())
        return withVerificationScope {
            val factory = injector.getInstance(SpinVerificationContext.Factory::class.java)
            val context = factory.create(config, executor, request, injector.getInstance(SpinCapabilityChecker::class.java))
            context.execute()
        }
    }

    override fun capabilityChecker(parentInjector: Injector, config: SpinConfig): BackendCapabilityChecker {
        return parentInjector.createChildInjector(SpinBackendModule()).getInstance(SpinCapabilityChecker::class.java)
    }
}

class SpinBackendModule : AbstractModule() {
    override fun configure() {
        bindScope(VerificationScoped::class.java, VerificationScope)
        install(FactoryModuleBuilder().build(SpinVerificationContext.Factory::class.java))
        install(FactoryModuleBuilder().build(SpinOperationVisitor.Factory::class.java))

        super.configure()
    }
}

class SpinVerificationContext @AssistedInject constructor(
    @param:Assisted private val config: SpinConfig,
    @param:Assisted override val executor: SpinExecutor,
    @Assisted request: BackendVerificationRequest,
    @Assisted capabilityChecker: BackendCapabilityChecker,
    private val spinModelTransformer: SpinModelTransformer,
    private val spinTraceParser: SpinTraceParser,
    private val spinLogVerdictParser: SpinLogVerdictParser,
    private val spinInlinedOxstsWitnessTransformer: SpinInlinedOxstsWitnessTransformer,
) : VerificationContext<SpinArtifacts, SpinVerdict>(
    backendId = "spin:${config.id}",
    configuredSoundness = config.soundness,
    request = request,
    capabilityChecker = capabilityChecker,
) {

    private val artifactManager = SpinArtifactManager(request.artifactOutputPath)

    override suspend fun prepare(model: EncodedModel): SpinArtifacts {
        currentCoroutineContext().ensureActive()
        logger.info { "[$backendId] generating Promela model" }
        val artifacts = spinModelTransformer.transform(model.inlinedOxsts)
        currentCoroutineContext().ensureActive()
        artifactManager.modelFile.apply {
            parentFile?.mkdirs()
        }.writeText(artifacts.promela)
        return artifacts
    }

    override suspend fun run(model: EncodedModel, artifacts: SpinArtifacts): SpinVerdict? {
        var logFile = artifactManager.logFile
        var errorFile = artifactManager.errorFile
        var exitCode = search(artifacts, statementMerging = true, logFile, errorFile)
        if (exceedsMergeLimit(logFile) || exceedsMergeLimit(errorFile)) {
            logger.info {
                "[$backendId] spin cannot merge the statements of a step (merge requires more than 256 bups), searching again without statement merging"
            }
            logFile = artifactManager.unmergedLogFile
            errorFile = artifactManager.unmergedErrorFile
            exitCode = search(artifacts, statementMerging = false, logFile, errorFile)
        }
        checkRejection(logFile, errorFile)

        val summary = logFile.takeIf {
            it.exists()
        }?.useLines {
            spinLogVerdictParser.summarize(it)
        } ?: return null

        val verdict = summary.toVerdict()
        if (verdict == null) {
            failureLineOf(logFile)?.let {
                error("Spin exited with code $exitCode: $it")
            }
        }
        if (verdict == null && summary.reportedNoErrors) {
            logger.warn {
                "[$backendId] pan reported no errors but the search was not exhaustive, treating the run as inconclusive."
            }
        }
        return verdict
    }

    private suspend fun search(
        artifacts: SpinArtifacts,
        statementMerging: Boolean,
        logFile: File,
        errorFile: File,
    ): Int {
        val spec = SpinExecutionSpecification(
            workingDirectory = artifactManager.modelFile.parentFile,
            modelFileName = artifactManager.modelFile.name,
            extraArguments = config.extraArguments,
            logFile = logFile,
            errorFile = errorFile,
            statementMerging = statementMerging,
            vectorSize = artifacts.vectorSize,
        )

        val result = executor.execute(spec)

        // spin exits 0 after a search, a violation included, and 1 on its own errors, which the output names
        if (result.exitCode != 0 && result.exitCode != 1) {
            checkRejection(logFile, errorFile)
            val failure = failureLineOf(logFile)
            val message = "Spin exited with code ${result.exitCode}"
            if (failure == null) {
                error(message)
            }
            error("$message: $failure")
        }
        return result.exitCode
    }

    private fun checkRejection(logFile: File, errorFile: File) {
        val rejection = listOf(logFile, errorFile).filter {
            it.exists()
        }.firstNotNullOfOrNull { file ->
            file.useLines {
                spinLogVerdictParser.rejection(it)
            }
        } ?: return
        error("Spin rejected the model: $rejection")
    }

    private fun failureLineOf(logFile: File): String? {
        return logFile.takeIf {
            it.exists()
        }?.useLines {
            spinLogVerdictParser.failureLineOf(it)
        }
    }

    private fun exceedsMergeLimit(file: File): Boolean {
        if (!file.exists()) {
            return false
        }
        return file.useLines {
            spinLogVerdictParser.exceedsMergeLimit(it)
        }
    }

    override fun interpret(rawVerdict: SpinVerdict?, artifacts: SpinArtifacts): VerificationVerdict {
        val verdict = if (artifacts.property.invertVerdict) {
            rawVerdict?.invert()
        } else {
            rawVerdict
        }
        return when (verdict) {
            SpinVerdict.True -> VerificationVerdict.Passed
            SpinVerdict.False -> VerificationVerdict.Failed
            null -> VerificationVerdict.Inconclusive
        }
    }

    override suspend fun buildWitness(
        model: EncodedModel,
        rawVerdict: SpinVerdict?,
        artifacts: SpinArtifacts,
    ): InlinedWitness? {
        if (rawVerdict != SpinVerdict.False || !artifactManager.trailFile.exists()) {
            return null
        }
        val replaySpec = SpinReplaySpecification(
            workingDirectory = artifactManager.modelFile.parentFile,
            modelFileName = artifactManager.modelFile.name,
            logFile = artifactManager.replayLogFile,
            errorFile = artifactManager.replayErrorFile,
        )
        val replayResult = executor.replayTrail(replaySpec)
        if (replayResult.exitCode != 0 && replayResult.exitCode != 1) {
            val failure = failureLineOf(artifactManager.replayLogFile)
            val message = "Spin's trail replay exited with code ${replayResult.exitCode}"
            if (failure == null) {
                throw WitnessFailedException(message)
            }
            throw WitnessFailedException("$message: $failure")
        }
        val trace = spinTraceParser.parse(artifactManager.replayLogFile) ?: return null
        logger.info { "[$backendId] parsed Spin trace with ${trace.states.size} state(s); building witness" }
        val witness = spinInlinedOxstsWitnessTransformer.transform(model.inlinedOxsts, trace, artifacts.addedNames)
        return artifacts.wholeDelay?.restore(witness) ?: witness
    }

    interface Factory {
        fun create(
            config: SpinConfig,
            executor: SpinExecutor,
            request: BackendVerificationRequest,
            capabilityChecker: BackendCapabilityChecker,
        ): SpinVerificationContext
    }
}
