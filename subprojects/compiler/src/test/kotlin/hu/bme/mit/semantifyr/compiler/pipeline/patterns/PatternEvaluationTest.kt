/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import com.google.inject.Injector
import hu.bme.mit.semantifyr.compiler.pipeline.CompilationModule
import hu.bme.mit.semantifyr.compiler.pipeline.CompilationRequest
import hu.bme.mit.semantifyr.compiler.pipeline.InlinedOxstsModelCreator
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.OxstsInstantiator
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.scopes.withCompilationScopeBlocking
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.xtext.nodemodel.util.NodeModelUtils
import org.junit.jupiter.api.Test
import java.nio.file.Files

@InjectWithOxsts
class PatternEvaluationTest {

    @Inject
    private lateinit var packageParseHelper: OxstsPackageParseHelper

    @Inject
    private lateinit var injector: Injector

    @Test
    fun `a helper pattern matches every transition step and an error pattern locates the state no step reaches`() {
        val source = testModel(javaClass, "junction.semantifyr")
        val parsed = packageParseHelper.parse(source)
        assertThat(parsed.resourceErrors).isEmpty()
        val modelPackage = parsed.oxstsPackage
        val patterns = modelPackage.declarations.filterIsInstance<PatternDeclaration>()
        val caseClass = modelPackage.declarations.filterIsInstance<ClassDeclaration>().single {
            it.name == "NorthCanTurnGreen"
        }

        val evaluation = evaluate(caseClass, patterns)

        val step = patterns.single {
            it.name == "step"
        }
        val steps = evaluation.matchesOf(step).map {
            it.toString()
        }
        assertThat(steps).containsExactlyInAnyOrder(
            "(root.north.red, root.north.green)",
            "(root.north.green, root.north.yellow)",
            "(root.north.yellow, root.north.red)",
            "(root.east.red, root.east.green)",
            "(root.east.green, root.east.yellow)",
            "(root.east.yellow, root.east.red)",
            "(root.pedestrians.stop, root.pedestrians.walk)",
            "(root.pedestrians.walk, root.pedestrians.stop)",
        )
        val violation = evaluation.violations.single()
        assertThat(violation.message).isEqualTo("Error pattern 'unreachableState' matches (root.pedestrians.blink)")
        assertThat((violation.location as FeatureDeclaration).name).isEqualTo("blink")
        val blinkLine = source.lines().indexOfFirst {
            "contains blink" in it
        } + 1
        assertThat(NodeModelUtils.findActualNodeFor(violation.location).startLine).isEqualTo(blinkLine)
    }

    private fun evaluate(
        caseClass: ClassDeclaration,
        patterns: List<PatternDeclaration>,
    ): PatternEvaluation {
        val compilationInjector = injector.createChildInjector(
            CompilationModule(
                ArtifactConfig.NONE,
                OptimizationConfig.NONE,
            ),
        )
        val outputDirectory = Files.createTempDirectory("pattern-evaluation-test-")
        val created = compilationInjector.getInstance(InlinedOxstsModelCreator::class.java).create(caseClass, outputDirectory)
        val request = CompilationRequest(
            inlinedOxsts = created.inlinedOxsts,
            outputDirectory = outputDirectory,
        )
        return withCompilationScopeBlocking(request) {
            val instantiated = compilationInjector.getInstance(OxstsInstantiator::class.java).instantiate(created)
            compilationInjector.getInstance(PatternEvaluator::class.java).evaluate(instantiated.instanceTree, patterns)
        }
    }

}
