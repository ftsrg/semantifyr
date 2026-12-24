/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.oxsts.lang.library.ClasspathBasedOxstsLibrary
import hu.bme.mit.semantifyr.oxsts.lang.utils.ResourceUriProvider
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierTestHelper
import hu.bme.mit.semantifyr.verifier.VerificationCase
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import org.eclipse.xtext.resource.FileExtensionProvider
import org.junit.jupiter.api.Named
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import kotlin.io.path.Path
import kotlin.io.path.createDirectories

// the mapper sets no capacity, so the fixture redefines it per port
class SysMLFifoCapacityTests {
    companion object {
        private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
        private val loader = injector.getInstance(SemantifyrLoader::class.java)
        private val discoverer = injector.getInstance(VerificationCaseDiscoverer::class.java)
        private val verifierTestHelper = injector.getInstance(SemantifyrVerifierTestHelper::class.java)
        private val artifactRoot = SysMLv2FrontendTestHelper.testArtifactRoot(SysMLFifoCapacityTests::class.java)
        private val fixture = Path("src", "semanticTest", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLFifoCapacityTests", "fifo_capacity.semantifyr")

        private val context by lazy {
            val extractionDirectory = artifactRoot.resolve("library").createDirectories()
            val library = ClasspathBasedOxstsLibrary(injector.getInstance(FileExtensionProvider::class.java), injector.getInstance(ResourceUriProvider::class.java), SysMLFifoCapacityTests::class.java.classLoader, SysMLv2Variant.Fifo.name.lowercase(), extractionDirectory)
            loader.startContext()
                .loadLibraryPaths(listOf(library.extractedLibraryPath))
                .loadModelPaths(listOf(fixture))
                .buildAndResolve()
        }

        @JvmStatic
        fun `Fifo Capacity Cases Should Pass`(): List<Arguments> {
            return discoverer.discover(context).map {
                Arguments.of(Named.of(it.qualifiedName.substringAfterLast("::"), it))
            }
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource
    suspend fun `Fifo Capacity Cases Should Pass`(case: VerificationCase) {
        verifierTestHelper.checkTestModel(
            context = context,
            case = case,
            verificationPortfolio = Portfolios.SmartFull,
            outputDirectory = artifactRoot,
        )
    }
}
