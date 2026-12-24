/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.nuxmv.verification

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
import hu.bme.mit.semantifyr.backends.nuxmv.artifacts.NuxmvArtifactManager
import hu.bme.mit.semantifyr.backends.nuxmv.executor.NuxmvExecutionSpecification
import hu.bme.mit.semantifyr.backends.nuxmv.executor.NuxmvExecutor
import hu.bme.mit.semantifyr.backends.nuxmv.executor.NuxmvExecutorKey
import hu.bme.mit.semantifyr.backends.nuxmv.trace.NuxmvInlinedOxstsWitnessTransformer
import hu.bme.mit.semantifyr.backends.nuxmv.trace.NuxmvLogVerdictParser
import hu.bme.mit.semantifyr.backends.nuxmv.trace.NuxmvTraceParser
import hu.bme.mit.semantifyr.backends.nuxmv.trace.NuxmvVerdict
import hu.bme.mit.semantifyr.backends.nuxmv.transformation.NuxmvArtifacts
import hu.bme.mit.semantifyr.backends.nuxmv.transformation.NuxmvBddCapabilityChecker
import hu.bme.mit.semantifyr.backends.nuxmv.transformation.NuxmvCapabilityChecker
import hu.bme.mit.semantifyr.backends.nuxmv.transformation.NuxmvExpressionVisitor
import hu.bme.mit.semantifyr.backends.nuxmv.transformation.NuxmvModelTransformer
import hu.bme.mit.semantifyr.backends.nuxmv.transformation.NuxmvOperationVisitor
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.warn
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

class NuxmvBackend : VerificationBackend<NuxmvConfig>() {
    override val id = "nuxmv"
    override val displayName = "nuXmv"
    override val executorKey = NuxmvExecutorKey

    override suspend fun verify(
        parentInjector: Injector,
        config: NuxmvConfig,
        request: BackendVerificationRequest,
        environment: ExecutionEnvironment,
    ): BackendVerificationResult {
        val executor = environment[NuxmvExecutorKey]
        logger.info { "[nuxmv:${config.id}] dispatching via ${executor::class.simpleName}" }

        val injector = parentInjector.createChildInjector(NuxmvBackendModule())
        return withVerificationScope {
            val factory = injector.getInstance(NuxmvVerificationContext.Factory::class.java)
            val context = factory.create(config, executor, request, capabilityCheckerOf(injector, config))
            context.execute()
        }
    }

    // go builds the BDD FSM, go_msat the SMT encoding
    override fun capabilityChecker(parentInjector: Injector, config: NuxmvConfig): BackendCapabilityChecker {
        return capabilityCheckerOf(parentInjector.createChildInjector(NuxmvBackendModule()), config)
    }

    private fun capabilityCheckerOf(injector: Injector, config: NuxmvConfig): BackendCapabilityChecker {
        if (config.setupCommand == "go") {
            return injector.getInstance(NuxmvBddCapabilityChecker::class.java)
        }
        return injector.getInstance(NuxmvCapabilityChecker::class.java)
    }
}

class NuxmvBackendModule : AbstractModule() {
    override fun configure() {
        bindScope(VerificationScoped::class.java, VerificationScope)
        install(FactoryModuleBuilder().build(NuxmvVerificationContext.Factory::class.java))
        install(FactoryModuleBuilder().build(NuxmvExpressionVisitor.Factory::class.java))
        install(FactoryModuleBuilder().build(NuxmvOperationVisitor.Factory::class.java))

        super.configure()
    }
}

class NuxmvVerificationContext @AssistedInject constructor(
    @param:Assisted private val config: NuxmvConfig,
    @param:Assisted override val executor: NuxmvExecutor,
    @Assisted request: BackendVerificationRequest,
    @Assisted capabilityChecker: BackendCapabilityChecker,
    private val nuxmvModelTransformer: NuxmvModelTransformer,
    private val nuxmvTraceParser: NuxmvTraceParser,
    private val nuxmvLogVerdictParser: NuxmvLogVerdictParser,
    private val nuxmvInlinedOxstsWitnessTransformer: NuxmvInlinedOxstsWitnessTransformer,
) : VerificationContext<NuxmvArtifacts, NuxmvVerdict>(
    backendId = "nuxmv:${config.id}",
    configuredSoundness = config.soundness,
    request = request,
    capabilityChecker = capabilityChecker,
) {

    private val artifactManager = NuxmvArtifactManager(request.artifactOutputPath)

    override suspend fun prepare(model: EncodedModel): NuxmvArtifacts {
        currentCoroutineContext().ensureActive()
        logger.info { "[$backendId] generating SMV model and command files" }
        val artifacts = nuxmvModelTransformer.transform(model.inlinedOxsts)
        currentCoroutineContext().ensureActive()

        artifactManager.modelFile.apply {
            parentFile?.mkdirs()
        }.writeText(artifacts.smv)

        val boundOption = config.bound?.let {
            " -k $it"
        } ?: ""
        val checkCommand = """${config.checkCommand}$boundOption -p "${artifacts.property.invariant}""""
        val cmdScript = buildString {
            appendLine("set on_failure_script_quits")
            // mangled names start with "__", the default prefix nuXmv hides from printed traces
            appendLine("""set traces_hiding_prefix "~"""")
            appendLine("""set input_file "${artifactManager.modelFile.absolutePath}"""")
            appendLine(config.setupCommand)
            appendLine("set default_trace_plugin 1")
            appendLine(checkCommand)
            appendLine("quit")
        }
        artifactManager.commandFile.writeText(cmdScript)

        return artifacts
    }

    override suspend fun run(model: EncodedModel, artifacts: NuxmvArtifacts): NuxmvVerdict? {
        val specification = NuxmvExecutionSpecification(
            workingDirectory = artifactManager.modelFile.parentFile,
            commandFile = artifactManager.commandFile,
            logFile = artifactManager.logFile,
            errorFile = artifactManager.errorFile,
        )

        val result = executor.execute(specification)

        val verdict = artifactManager.logFile.takeIf {
            it.exists()
        }?.useLines {
            nuxmvLogVerdictParser.parse(it)
        }
        if (verdict == null) {
            checkRejection()
        }

        val unexpectedExit = result.exitCode != 0 && result.exitCode != 1
        if (verdict != null && !unexpectedExit) {
            return verdict
        }
        val failure = listOf(artifactManager.logFile, artifactManager.errorFile).filter {
            it.exists()
        }.firstNotNullOfOrNull { file ->
            file.useLines {
                nuxmvLogVerdictParser.failureLineOf(it)
            }
        }
        if (failure == null && !unexpectedExit) {
            return null
        }
        val message = "nuXmv exited with code ${result.exitCode}"
        if (failure == null) {
            error(message)
        }
        error("$message: $failure")
    }

    private fun checkRejection() {
        val rejection = listOf(artifactManager.errorFile, artifactManager.logFile).filter {
            it.exists()
        }.firstNotNullOfOrNull { file ->
            file.useLines {
                nuxmvLogVerdictParser.rejection(it)
            }
        } ?: return
        error("nuXmv rejected the model: $rejection")
    }

    override fun interpret(rawVerdict: NuxmvVerdict?, artifacts: NuxmvArtifacts): VerificationVerdict {
        val verdict = if (artifacts.property.invertVerdict) {
            rawVerdict?.invert()
        } else {
            rawVerdict
        }
        return when (verdict) {
            NuxmvVerdict.True -> VerificationVerdict.Passed
            NuxmvVerdict.False -> VerificationVerdict.Failed
            null -> VerificationVerdict.Inconclusive
        }
    }

    override suspend fun buildWitness(
        model: EncodedModel,
        rawVerdict: NuxmvVerdict?,
        artifacts: NuxmvArtifacts,
    ): InlinedWitness? {
        if (rawVerdict != NuxmvVerdict.False) {
            return null
        }
        val trace = nuxmvTraceParser.parse(artifactManager.logFile) ?: return null
        logger.info { "[$backendId] parsed nuXmv trace with ${trace.states.size} state(s). Building witness" }
        return nuxmvInlinedOxstsWitnessTransformer.transform(model.inlinedOxsts, trace, artifacts.auxiliaryNames)
    }

    interface Factory {
        fun create(
            config: NuxmvConfig,
            executor: NuxmvExecutor,
            request: BackendVerificationRequest,
            capabilityChecker: BackendCapabilityChecker,
        ): NuxmvVerificationContext
    }
}
