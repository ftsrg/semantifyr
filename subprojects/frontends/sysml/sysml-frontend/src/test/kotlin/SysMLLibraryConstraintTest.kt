/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.context.FlattenedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.PatternViolationException
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.oxsts.lang.library.ClasspathBasedOxstsLibrary
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.verifier.FakeBackend
import hu.bme.mit.semantifyr.verifier.FakeConfig
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.xtext.EcoreUtil2
import org.eclipse.xtext.resource.FileExtensionProvider
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readLines

// the libraries state their assumptions as error predicates of their own
class SysMLLibraryConstraintTest {

    private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
    private val loader = injector.getInstance(SemantifyrLoader::class.java)
    private val exhibitedStatesFixture = Path("src", "test", "resources", "SysMLLibraryConstraintTest", "exhibited_states.semantifyr")
    private val portCapacityFixture = Path("src", "test", "resources", "SysMLLibraryConstraintTest", "port_capacity.semantifyr")

    @TempDir
    lateinit var temporaryDirectory: Path

    @ParameterizedTest
    @EnumSource(SysMLv2Variant::class)
    fun `a part exhibiting two states is one compile error located on the part's declaration`(variant: SysMLv2Variant) {
        val exception = assertThrows<PatternViolationException> {
            compile(variant, "TwoExhibitedStatesCase")
        }

        val systemLine = exhibitedStatesFixture.readLines().indexOfFirst {
            "contains system: TwoStateMachine" in it
        } + 1
        assertThat(exception.violations).hasSize(1)
        assertThat(exception.message).isEqualTo("exhibited_states.semantifyr:$systemLine: Error predicate 'severalExhibitedStates' matches (root.system)")
    }

    @ParameterizedTest
    @EnumSource(SysMLv2Variant::class)
    fun `a part exhibiting one state compiles`(variant: SysMLv2Variant) {
        val compiled = compile(variant, "OneExhibitedStateCase")

        assertThat(compiled.inlinedOxsts.variables).isNotEmpty()
    }

    @Test
    fun `a port of negative capacity is one compile error located on the port's declaration`() {
        val exception = assertThrows<PatternViolationException> {
            compile(SysMLv2Variant.Fifo, "NegativeCapacityCase", portCapacityFixture)
        }

        // the input port is declared on the line after its class
        val inputLine = portCapacityFixture.readLines().indexOfFirst {
            "class BrokenReceiver" in it
        } + 2
        assertThat(exception.message).isEqualTo("port_capacity.semantifyr:$inputLine: Error predicate 'negativeCapacity' matches (root.system.input)")
    }

    @Test
    fun `a port of one slot compiles`() {
        assertDoesNotThrow {
            compile(SysMLv2Variant.Fifo, "SingleSlotCase", portCapacityFixture)
        }
    }

    // the fixture beside the SysML model is what the mapper emits for it, with its name map
    @Test
    suspend fun `the frontend shows a library error on the SysML element that produced the declaration`() {
        val sourcePath = exhibitedStatesFixture.resolveSibling("exhibited_states.sysml")
        val frontend = SysMLv2Frontend.builder()
            .source(sourcePath)
            .compiledOxstsPath(exhibitedStatesFixture)
            .injector(injector)
            .loader(loader)
            .portfolio(SingleBackendPortfolio(FakeBackend("unreached") { error("the case does not compile") }, FakeConfig("unreached")))
            .artifacts(ArtifactConfig.NONE)
            .outputDirectory(temporaryDirectory.resolve("output"))
            .build()
        val case = frontend.verificationCases().single {
            it.qualifiedName.endsWith("::TwoExhibitedStatesCase")
        }

        val exception = assertThrows<PatternViolationException> {
            frontend.verify(case)
        }

        assertThat(exception.message).isEqualTo("exhibited_states.sysml: TwoExhibitedStatesCase::system: Error predicate 'severalExhibitedStates' matches (root.system)")
    }

    private fun compile(
        variant: SysMLv2Variant,
        caseName: String,
        fixture: Path = exhibitedStatesFixture,
    ): FlattenedCompilationContext {
        val extractionDirectory = temporaryDirectory.resolve("library").createDirectories()
        val library = ClasspathBasedOxstsLibrary(injector.getInstance(FileExtensionProvider::class.java), javaClass.classLoader, variant.resourcePrefix, extractionDirectory)
        val context = loader.startContext()
            .loadLibraryPaths(listOf(library.extractedLibraryPath))
            .loadModelPaths(listOf(fixture))
            .buildAndResolve()
        val case = context.modelResources.flatMap {
            EcoreUtil2.eAllOfType(it.contents.single(), ClassDeclaration::class.java)
        }.single {
            it.name == caseName
        }
        return SemantifyrCompiler(injector, ArtifactConfig.NONE).compile(case, temporaryDirectory.resolve("output"))
    }
}
