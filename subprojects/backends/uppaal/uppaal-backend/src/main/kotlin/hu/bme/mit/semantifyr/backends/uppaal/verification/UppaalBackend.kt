/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.verification

import com.google.inject.AbstractModule
import com.google.inject.Injector
import com.google.inject.assistedinject.Assisted
import com.google.inject.assistedinject.AssistedInject
import com.google.inject.assistedinject.FactoryModuleBuilder
import hu.bme.mit.semantifyr.backend.BackendCapabilityChecker
import hu.bme.mit.semantifyr.backend.BackendUnsupportedException
import hu.bme.mit.semantifyr.backend.BackendVerificationRequest
import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.EncodedModel
import hu.bme.mit.semantifyr.backend.SoundnessDirection
import hu.bme.mit.semantifyr.backend.VerificationBackend
import hu.bme.mit.semantifyr.backend.VerificationContext
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.backend.scopes.VerificationScope
import hu.bme.mit.semantifyr.backend.scopes.VerificationScoped
import hu.bme.mit.semantifyr.backend.scopes.withVerificationScope
import hu.bme.mit.semantifyr.backend.witness.InlinedWitness
import hu.bme.mit.semantifyr.backends.uppaal.artifacts.UppaalArtifactManager
import hu.bme.mit.semantifyr.backends.uppaal.executor.UppaalExecutionSpecification
import hu.bme.mit.semantifyr.backends.uppaal.executor.UppaalExecutor
import hu.bme.mit.semantifyr.backends.uppaal.executor.UppaalExecutorKey
import hu.bme.mit.semantifyr.backends.uppaal.trace.UppaalInlinedOxstsWitnessTransformer
import hu.bme.mit.semantifyr.backends.uppaal.trace.UppaalLogVerdictParser
import hu.bme.mit.semantifyr.backends.uppaal.trace.UppaalTraceParser
import hu.bme.mit.semantifyr.backends.uppaal.trace.UppaalVerdict
import hu.bme.mit.semantifyr.backends.uppaal.transformation.UppaalArtifacts
import hu.bme.mit.semantifyr.backends.uppaal.transformation.UppaalCapabilityChecker
import hu.bme.mit.semantifyr.backends.uppaal.transformation.UppaalModelTransformer
import hu.bme.mit.semantifyr.backends.uppaal.transformation.UppaalOperationVisitor
import hu.bme.mit.semantifyr.backends.uppaal.transformation.UppaalOverApproximationCapabilityChecker
import hu.bme.mit.semantifyr.backends.uppaal.transformation.UppaalVariableKind
import hu.bme.mit.semantifyr.backends.uppaal.transformation.UppaalVariableTransformer
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.logging.info
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

private const val SYMBOLIC_TRACE_FLAG = "-y"

class UppaalBackend : VerificationBackend<UppaalConfig>() {
    override val id = "uppaal"
    override val displayName = "Uppaal"
    override val executorKey = UppaalExecutorKey

    override suspend fun verify(
        parentInjector: Injector,
        config: UppaalConfig,
        request: BackendVerificationRequest,
        environment: ExecutionEnvironment,
    ): BackendVerificationResult {
        val executor = environment[UppaalExecutorKey]
        logger.info { "[uppaal:${config.id}] dispatching via ${executor::class.simpleName}" }

        val injector = parentInjector.createChildInjector(UppaalBackendModule())
        return withVerificationScope {
            val factory = injector.getInstance(UppaalVerificationContext.Factory::class.java)
            val context = factory.create(config, executor, request, capabilityCheckerOf(injector, config))
            context.execute()
        }
    }

    override fun capabilityChecker(parentInjector: Injector, config: UppaalConfig): BackendCapabilityChecker {
        return capabilityCheckerOf(parentInjector.createChildInjector(UppaalBackendModule()), config)
    }

    private fun capabilityCheckerOf(injector: Injector, config: UppaalConfig): BackendCapabilityChecker {
        if (config.soundness == SoundnessDirection.OverApproximating) {
            return injector.getInstance(UppaalOverApproximationCapabilityChecker::class.java)
        }
        return injector.getInstance(UppaalCapabilityChecker::class.java)
    }
}

class UppaalBackendModule : AbstractModule() {
    override fun configure() {
        bindScope(VerificationScoped::class.java, VerificationScope)
        install(FactoryModuleBuilder().build(UppaalVerificationContext.Factory::class.java))
        install(FactoryModuleBuilder().build(UppaalOperationVisitor.Factory::class.java))

        super.configure()
    }
}

class UppaalVerificationContext @AssistedInject constructor(
    @param:Assisted private val config: UppaalConfig,
    @param:Assisted override val executor: UppaalExecutor,
    @Assisted request: BackendVerificationRequest,
    @Assisted capabilityChecker: BackendCapabilityChecker,
    private val uppaalModelTransformer: UppaalModelTransformer,
    private val uppaalTraceParser: UppaalTraceParser,
    private val uppaalLogVerdictParser: UppaalLogVerdictParser,
    private val uppaalInlinedOxstsWitnessTransformer: UppaalInlinedOxstsWitnessTransformer,
    private val uppaalVariableTransformer: UppaalVariableTransformer,
) : VerificationContext<UppaalArtifacts, UppaalVerdict>(
    backendId = "uppaal:${config.id}",
    configuredSoundness = config.soundness,
    request = request,
    capabilityChecker = capabilityChecker,
) {

    private val artifactManager = UppaalArtifactManager(request.artifactOutputPath)

    override suspend fun prepare(model: EncodedModel): UppaalArtifacts {
        currentCoroutineContext().ensureActive()
        logger.info { "[$backendId] generating Uppaal XML and query files" }
        val artifacts = uppaalModelTransformer.transform(model.inlinedOxsts)
        currentCoroutineContext().ensureActive()
        artifactManager.modelFile.apply {
            parentFile?.mkdirs()
        }.writeText(artifacts.modelXml)
        artifactManager.queryFile.writeText(artifacts.query + "\n")
        return artifacts
    }

    override suspend fun run(model: EncodedModel, artifacts: UppaalArtifacts): UppaalVerdict? {
        val workingDir = artifactManager.modelFile.parentFile
        val arguments = config.parameters.takeIf {
            it.isNotBlank()
        }?.split(" ") ?: emptyList()
        val command = arguments + symbolicTraceFlag(model) + listOf(artifactManager.modelFile.name, artifactManager.queryFile.name)

        val spec = UppaalExecutionSpecification(
            workingDirectory = workingDir,
            command = command,
            logFile = artifactManager.logFile,
            errorFile = artifactManager.errorFile,
        )

        val result = executor.execute(spec)

        detectOutOfRangeError(model)

        val verdict = artifactManager.logFile.takeIf {
            it.exists()
        }?.useLines {
            uppaalLogVerdictParser.parse(it)
        }
        if (verdict == null) {
            checkRejection()
        }

        val unexpectedExit = result.exitCode != 0 && result.exitCode != 1
        if (verdict != null && !unexpectedExit) {
            return verdict
        }
        val failure = listOf(artifactManager.errorFile, artifactManager.logFile).filter {
            it.exists()
        }.firstNotNullOfOrNull { file ->
            file.useLines {
                uppaalLogVerdictParser.failureLineOf(it)
            }
        }
        if (failure == null && !unexpectedExit) {
            return null
        }
        val message = "verifyta exited with code ${result.exitCode}"
        if (failure == null) {
            error(message)
        }
        error("$message: $failure")
    }

    // Uppaal's concrete trace rounds its delays and fails on long runs of small ones
    private fun symbolicTraceFlag(model: EncodedModel): List<String> {
        val hasClocks = model.inlinedOxsts.variables.any {
            uppaalVariableTransformer.kindOf(it) == UppaalVariableKind.Clock
        }
        if (!hasClocks) {
            return emptyList()
        }
        return listOf(SYMBOLIC_TRACE_FLAG)
    }

    private fun checkRejection() {
        val rejection = listOf(artifactManager.errorFile, artifactManager.logFile).filter {
            it.exists()
        }.firstNotNullOfOrNull { file ->
            file.useLines {
                uppaalLogVerdictParser.rejection(it)
            }
        } ?: return
        error("verifyta rejected the model: $rejection")
    }

    private fun detectOutOfRangeError(model: EncodedModel) {
        val assignment = artifactManager.errorFile.takeIf {
            it.exists()
        }?.useLines {
            uppaalLogVerdictParser.parseOutOfRangeAssignment(it)
        } ?: return
        val description = "an assignment of ${assignment.value} outside the declared range"
        val construct = uppaalVariableTransformer.variableOf(assignment.variable)?.let {
            describe(model.originalOf(it), description)
        } ?: "$description (${assignment.variable})"
        throw BackendUnsupportedException("$backendId does not support $construct")
    }

    override fun interpret(rawVerdict: UppaalVerdict?, artifacts: UppaalArtifacts): VerificationVerdict {
        return when (rawVerdict) {
            UppaalVerdict.Satisfied -> VerificationVerdict.Passed
            UppaalVerdict.Unsatisfied -> VerificationVerdict.Failed
            null -> VerificationVerdict.Inconclusive
        }
    }

    override suspend fun buildWitness(
        model: EncodedModel,
        rawVerdict: UppaalVerdict?,
        artifacts: UppaalArtifacts,
    ): InlinedWitness? {
        if (rawVerdict == null) {
            return null
        }
        val trace = uppaalTraceParser.parse(artifactManager.logFile)
        if (trace == null) {
            logger.info { "[$backendId] no diagnostic trace in ${artifactManager.logFile.name}" }
            return null
        }
        logger.info { "[$backendId] parsed Uppaal trace with ${trace.states.size} state(s); building witness" }
        return uppaalInlinedOxstsWitnessTransformer.transform(model.inlinedOxsts, trace, artifacts.clockEdges)
    }

    interface Factory {
        fun create(
            config: UppaalConfig,
            executor: UppaalExecutor,
            request: BackendVerificationRequest,
            capabilityChecker: BackendCapabilityChecker,
        ): UppaalVerificationContext
    }
}
