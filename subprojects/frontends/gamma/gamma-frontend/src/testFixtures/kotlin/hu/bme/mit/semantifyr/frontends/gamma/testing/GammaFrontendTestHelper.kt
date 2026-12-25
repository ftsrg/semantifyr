/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.testing

import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.executor.ExecutionEnvironment
import hu.bme.mit.semantifyr.frontends.gamma.GammaFrontend
import hu.bme.mit.semantifyr.frontends.gamma.GammaVariant
import hu.bme.mit.semantifyr.frontends.gamma.GammaVerificationCase
import hu.bme.mit.semantifyr.frontends.gamma.GammaVerificationResult
import hu.bme.mit.semantifyr.frontends.gamma.discovery.GammaVerificationCaseDiscoverer
import hu.bme.mit.semantifyr.frontends.gamma.lang.GammaStandaloneSetup
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaModelPackage
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaRoot
import hu.bme.mit.semantifyr.frontends.gamma.reader.GammaReader
import hu.bme.mit.semantifyr.logging.info
import hu.bme.mit.semantifyr.logging.loggerFactory
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.oxsts.lang.semantics.clock.ClockTestAnalysis
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.assertVerdict
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import java.nio.file.Path
import kotlin.io.path.ExperimentalPathApi
import kotlin.io.path.Path
import kotlin.io.path.copyToRecursively
import kotlin.io.path.createParentDirectories
import kotlin.io.path.deleteRecursively
import kotlin.io.path.readText
import kotlin.io.path.writeText
import kotlin.time.Duration
import kotlin.time.Duration.Companion.minutes

class GammaFrontendTestHelper {

    private val logger by loggerFactory()

    private val gammaInjector = GammaStandaloneSetup().createInjectorAndDoEMFRegistration()
    private val oxstsInjector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
    private val gammaReader = gammaInjector.getInstance(GammaReader::class.java)
    private val workspaces = mutableMapOf<Path, Map<Path, GammaRoot>>()
    private val gammaDiscoverer = gammaInjector.getInstance(GammaVerificationCaseDiscoverer::class.java)

    fun discover(sourcePath: Path): List<GammaVerificationCase> {
        val gammaModel = gammaReader.readGammaFile(sourcePath.toFile())
        return gammaDiscoverer.discover(gammaModel)
    }

    fun discoverInWorkspace(workspace: Path, file: String): List<GammaVerificationCase> {
        val workspaceRoot = workspace.toAbsolutePath().normalize()
        val roots = workspaces.getOrPut(workspaceRoot) {
            val examplesRoot = GammaCorpus.examples.toAbsolutePath().normalize()
            val files = if (workspaceRoot == examplesRoot) {
                gammaReader.workspaceFiles(workspace)
            } else {
                gammaReader.workspaceFiles(workspace) + gammaReader.workspaceFiles(GammaCorpus.examples)
            }
            files.zip(gammaReader.readGammaFiles(files)).associate { (workspaceFile, root) ->
                workspaceFile.toPath().toAbsolutePath().normalize() to root
            }
        }
        val gammaModel = roots.getValue(workspace.resolve(file).toAbsolutePath().normalize()) as GammaModelPackage
        return gammaDiscoverer.discover(gammaModel)
    }

    fun buildFrontend(
        portfolio: VerificationPortfolio,
        outputDirectory: Path,
        variant: GammaVariant = GammaVariant.Default,
        timeout: Duration = 30.minutes,
        artifacts: ArtifactConfig = ArtifactConfig.ALL,
        environment: ExecutionEnvironment = ExecutionEnvironment.Empty,
        libraryPath: Path? = null,
    ): GammaFrontend {
        val builder = GammaFrontend.Builder()
            .variant(variant)
            .gammaInjector(gammaInjector)
            .oxstsInjector(oxstsInjector)
            .portfolio(portfolio)
            .environment(environment)
            .timeout(timeout)
            .artifacts(artifacts)
            .outputDirectory(outputDirectory)
        if (libraryPath != null) {
            builder.libraryPaths(listOf(libraryPath))
        }
        return builder.build()
    }

    suspend fun checkVerificationCase(
        frontend: GammaFrontend,
        gammaVerificationCase: GammaVerificationCase,
        expectedVerdict: VerificationVerdict,
    ): GammaVerificationResult {
        val result = frontend.verify(gammaVerificationCase)
        assertVerdict(gammaVerificationCase.qualifiedName, expectedVerdict, result.outcome.report.result)
        return result
    }

    fun compileToOxsts(
        gammaVerificationCase: GammaVerificationCase,
        outputDirectory: Path,
    ): InlinedOxsts {
        val compiledCase = buildFrontend(Portfolios.SmartFull, outputDirectory.resolve("gamma")).compile(gammaVerificationCase)
        return SemantifyrCompiler(oxstsInjector, ArtifactConfig.NONE).compile(
            compiledCase.verificationCase.classDeclaration,
            outputDirectory.resolve("oxsts"),
        ).inlinedOxsts
    }

    fun clockTestAnalysis(): ClockTestAnalysis {
        return oxstsInjector.getInstance(ClockTestAnalysis::class.java)
    }

    @OptIn(ExperimentalPathApi::class)
    fun writeLibraryVariant(
        libraryPath: Path,
        file: String,
        original: String,
        replacement: String,
    ): Path {
        libraryPath.deleteRecursively()
        GammaCorpus.library.copyToRecursively(libraryPath.createParentDirectories(), followLinks = false)
        val variedFile = libraryPath.resolve(file)
        val text = variedFile.readText().replace("\r\n", "\n")
        require(text.split(original).size == 2) {
            "'$file' does not hold what the variant replaces exactly once"
        }
        variedFile.writeText(text.replace(original, replacement))
        return libraryPath
    }

    companion object {
        @JvmStatic
        fun testArtifactRoot(testClass: Class<*>): Path {
            return Path("build", "test-artifacts", testClass.simpleName)
        }
    }
}
