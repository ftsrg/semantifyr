/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.context.FlattenedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.LocatedPatternViolation
import hu.bme.mit.semantifyr.compiler.pipeline.patterns.PatternViolation
import hu.bme.mit.semantifyr.compiler.pipeline.utils.pathFromRoot
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.oxsts.lang.library.ClasspathBasedOxstsLibrary
import hu.bme.mit.semantifyr.oxsts.lang.utils.ResourceUriProvider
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

class SysMLLibraryConstraintTest {

    private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
    private val loader = injector.getInstance(SemantifyrLoader::class.java)
    private val exhibitedStatesFixture = Path("src", "test", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLLibraryConstraintTest", "exhibited_states.semantifyr")
    private val portCapacityFixture = Path("src", "test", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "sysml", "SysMLLibraryConstraintTest", "port_capacity.semantifyr")

    @TempDir
    lateinit var temporaryDirectory: Path

    @ParameterizedTest
    @EnumSource(SysMLv2Variant::class)
    fun `a part exhibiting two states is one compile error`(variant: SysMLv2Variant) {
        val exception = assertThrows<LocatedDiagnosticException> {
            compile(variant, "TwoExhibitedStatesCase")
        }

        val violation = (exception.diagnostics.single() as LocatedPatternViolation).violation as PatternViolation.ErrorPredicate
        assertThat(violation.definition.name).isEqualTo("severalExhibitedStates")
        assertThat(pathsOf(violation.match.arguments)).containsExactly("root.system")
    }

    @Test
    fun `a port of negative capacity is one compile error`() {
        val exception = assertThrows<LocatedDiagnosticException> {
            compile(SysMLv2Variant.Fifo, "NegativeCapacityCase", portCapacityFixture)
        }

        val violation = (exception.diagnostics.single() as LocatedPatternViolation).violation as PatternViolation.ErrorPredicate
        assertThat(violation.definition.name).isEqualTo("negativeCapacity")
        assertThat(pathsOf(violation.match.arguments)).containsExactly("root.system.input")
    }

    private fun compile(
        variant: SysMLv2Variant,
        caseName: String,
        fixture: Path = exhibitedStatesFixture,
    ): FlattenedCompilationContext {
        val extractionDirectory = temporaryDirectory.resolve("library").createDirectories()
        val library = ClasspathBasedOxstsLibrary(injector.getInstance(FileExtensionProvider::class.java), injector.getInstance(ResourceUriProvider::class.java), javaClass.classLoader, variant.resourcePrefix, extractionDirectory)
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

    private fun pathsOf(arguments: List<Any>): List<String> {
        return arguments.map { argument ->
            (argument as Instance).pathFromRoot().joinToString(".") {
                it.domain.name
            }
        }
    }
}
