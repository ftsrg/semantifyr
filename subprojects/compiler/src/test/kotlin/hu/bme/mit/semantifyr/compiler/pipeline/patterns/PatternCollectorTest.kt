/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.InstanceTree
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class PatternCollectorTest : PatternEvaluationTestBase() {

    @Test
    fun `the error predicates of the case's imports and the instances' packages and classes are checked`() {
        val checked = namesOf {
            checkedPatterns(it)
        }

        assertThat(checked).containsExactlyInAnyOrder("middle", "classes", "base", "peers", "invariant")
    }

    @Test
    fun `the evaluable patterns are the checked ones and the patterns their packages call`() {
        val evaluable = namesOf {
            evaluablePatterns(it)
        }

        assertThat(evaluable).containsExactlyInAnyOrder("middle", "classes", "base", "peers", "invariant", "far", "near", "spared", "relayed")
    }

    @Test
    fun `a class member is held by the instances of its class and a package member by the universe`() {
        val packages = parsed()
        val classes = packages.single {
            it.name == "patterns::classes"
        }

        prepare(packages.last().classNamed("Case"), OptimizationConfig.NONE) {
            val patternCollector = it.compilationInjector.getInstance(PatternCollector::class.java)
            val universe = it.context.instanceTree.rootInstance

            assertThat(patternCollector.holdersOf(classes.classNamed("Part").patternNamed("invariant"), universe)).containsExactly(instanceAt(it, "root.part"))
            assertThat(patternCollector.holdersOf(classes.patternNamed("classes"), universe)).containsExactly(universe)
        }
    }

    private fun namesOf(select: PatternCollector.(InstanceTree) -> Collection<PatternDefinition>): List<String> {
        return prepare(parsed().last().classNamed("Case"), OptimizationConfig.NONE) { prepared ->
            prepared.compilationInjector.getInstance(PatternCollector::class.java).select(prepared.context.instanceTree).map {
                it.name
            }
        }
    }

    private fun parsed(): List<OxstsModelPackage> {
        return parse(
            listOf(
                "middle.semantifyr",
                "base.semantifyr",
                "hidden.semantifyr",
                "classes.semantifyr",
                "unrelated.semantifyr",
                "remote.semantifyr",
                "model.semantifyr",
            ).associateWith {
                testModel(javaClass, it)
            },
        )
    }

}
