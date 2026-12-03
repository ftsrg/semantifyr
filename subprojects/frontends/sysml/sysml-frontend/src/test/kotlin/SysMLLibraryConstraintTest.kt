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
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.xtext.EcoreUtil2
import org.eclipse.xtext.resource.FileExtensionProvider
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readLines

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
        val violation = exception.violations.single()
        assertThat(violation.source.name).isEqualTo("severalExhibitedStates")
        assertThat(violation.match.toString()).isEqualTo("(root.system)")
        assertThat(violation.locationText).isEqualTo("exhibited_states.semantifyr:$systemLine")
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
        val violation = exception.violations.single()
        assertThat(violation.source.name).isEqualTo("negativeCapacity")
        assertThat(violation.match.toString()).isEqualTo("(root.system.input)")
        assertThat(violation.locationText).isEqualTo("port_capacity.semantifyr:$inputLine")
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
