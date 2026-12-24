/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import hu.bme.mit.semantifyr.benchmark.Benchmark
import hu.bme.mit.semantifyr.benchmark.BenchmarkEnvironment
import hu.bme.mit.semantifyr.benchmark.BenchmarkRun
import hu.bme.mit.semantifyr.benchmark.Measurement
import hu.bme.mit.semantifyr.benchmark.ratioOfMeans
import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.CompilationObserver
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import kotlin.io.path.Path

private const val WARM_UP_REPETITIONS = 5

private const val REPETITIONS = 25

private const val PLAIN = "plain"

// what recording adds to the compilation of every case of one model, whose path and library are system properties
class CoverageCostBenchmark : Benchmark<Int>() {

    private val logger by loggerFactory()

    private val injector by lazy {
        OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
    }

    private val configurations = mapOf(
        PLAIN to null,
        "static" to CoverageTime.Static,
        "compile-time" to CoverageTime.CompileTime,
    )

    override fun measure(environment: BenchmarkEnvironment): BenchmarkRun<Int> {
        val run = BenchmarkRun<Int>()
        repeat(REPETITIONS) {
            for ((name, upTo) in configurations) {
                run.add(
                    environment,
                    name,
                    upTo,
                    environment.inThisJvm {
                        compileAll(it, upTo)
                    },
                )
            }
        }
        return run
    }

    private fun compileAll(measurement: Measurement, upTo: CoverageTime?): Int {
        val context = injector.getInstance(SemantifyrLoader::class.java)
            .startContext()
            .loadLibraries(Path(System.getProperty("benchmark.library")))
            .loadModel(Path(System.getProperty("benchmark.model")))
            .buildAndResolve()
        val cases = injector.getInstance(VerificationCaseDiscoverer::class.java).discover(context)
        val compiler = SemantifyrCompiler(injector, ArtifactConfig.NONE)
        val staticReach = injector.getInstance(StaticReach::class.java)
        val redefinitionHandler = injector.getInstance(RedefinitionHandler::class.java)
        val domainMemberCollectionProvider = injector.getInstance(DomainMemberCollectionProvider::class.java)
        val instruments = measurement.measured()
        val catalogue = instruments.spans.measure("catalogue") {
            upTo?.let {
                injector.getInstance(LibraryCatalogueBuilder::class.java).build(context.resourceSet)
            }
        }
        instruments.spans.measure("cases") {
            for ((index, case) in cases.withIndex()) {
                val observer = if (catalogue != null && upTo == CoverageTime.CompileTime) {
                    CompilationRecorder(catalogue, redefinitionHandler, domainMemberCollectionProvider)
                } else {
                    CompilationObserver.None
                }
                compiler.compile(case.classDeclaration, instruments.processes.directory.resolve("$index"), observer)
                if (catalogue != null) {
                    staticReach.reachedBy(case.classDeclaration, catalogue)
                }
            }
        }
        return cases.size
    }

    override fun analyze(run: BenchmarkRun<Int>) {
        fun seconds(configuration: String, span: String): List<Double> {
            return run.repetitionsOf(configuration).drop(WARM_UP_REPETITIONS).mapNotNull {
                it.measuredCall?.spanSeconds(span)
            }
        }
        for (configuration in configurations.keys) {
            val cases = seconds(configuration, "cases")
            logger.info {
                "$configuration: ${cases.average()} s for the cases, ${seconds(configuration, "catalogue").average()} s for the catalogue, cases against $PLAIN ${ratioOfMeans(seconds(PLAIN, "cases"), cases)}"
            }
        }
    }
}
