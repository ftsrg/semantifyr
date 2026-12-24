/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import com.google.inject.Provider
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.InliningTestBase
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.Instance
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.utils.pathFromRoot
import hu.bme.mit.semantifyr.compiler.pipeline.utils.treeSequence
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.util.EcoreUtil
import org.eclipse.xtext.resource.XtextResourceSet
import org.eclipse.xtext.testing.util.ParseHelper

abstract class PatternEvaluationTestBase : InliningTestBase() {

    @Inject
    private lateinit var modelParseHelper: ParseHelper<OxstsModelPackage>

    @Inject
    private lateinit var resourceSetProvider: Provider<XtextResourceSet>

    protected fun matchesOf(
        caseClass: ClassDeclaration,
        pattern: PatternDeclaration,
    ): List<List<Any>> {
        return prepare(caseClass, OptimizationConfig.NONE) { prepared ->
            evaluatorOf(prepared, pattern).matchesOf(pattern).map {
                argumentsOf(it)
            }
        }
    }

    protected fun argumentsOf(match: PatternMatch): List<Any> {
        return match.arguments.map {
            if (it is Instance) {
                pathOf(it)
            } else {
                it
            }
        }
    }

    protected fun pathOf(instance: Instance): String {
        return instance.pathFromRoot().joinToString(".") {
            it.domain.name
        }
    }

    protected fun instanceAt(
        prepared: Prepared,
        path: String,
    ): Instance {
        return prepared.context.instanceTree.rootInstance.treeSequence().single {
            pathOf(it) == path
        }
    }

    protected fun evaluatorOf(
        prepared: Prepared,
        definition: PatternDefinition,
        instance: Instance = prepared.context.instanceTree.rootInstance,
    ): PatternEvaluator {
        return prepared.compilationInjector.getInstance(PatternEvaluatorProvider::class.java).getEvaluator(instance, definition)
    }

    protected fun parse(
        text: String,
        fileName: String,
    ): OxstsModelPackage {
        return parse(mapOf(fileName to text)).single()
    }

    protected fun parseTestModel(fileName: String): OxstsModelPackage {
        return parse(testModel(javaClass, fileName), fileName)
    }

    protected fun parse(files: Map<String, String>): List<OxstsModelPackage> {
        val resourceSet = resourceSetProvider.get()
        val packages = files.map { (fileName, text) ->
            modelParseHelper.parse(text, URI.createURI(fileName), resourceSet)
        }
        EcoreUtil.resolveAll(resourceSet)
        for (modelPackage in packages) {
            assertThat(modelPackage.eResource().errors).isEmpty()
        }
        return packages
    }

    protected fun OxstsModelPackage.classNamed(name: String): ClassDeclaration {
        return declarations.filterIsInstance<ClassDeclaration>().single {
            it.name == name
        }
    }

    protected fun OxstsModelPackage.featureNamed(name: String): FeatureDeclaration {
        return declarations.filterIsInstance<FeatureDeclaration>().single {
            it.name == name
        }
    }

    protected fun ClassDeclaration.featureNamed(name: String): FeatureDeclaration {
        return members.filterIsInstance<FeatureDeclaration>().single {
            it.name == name
        }
    }

    protected fun OxstsModelPackage.patternNamed(name: String): PatternDeclaration {
        return declarations.filterIsInstance<PatternDeclaration>().single {
            it.name == name
        }
    }

    protected fun ClassDeclaration.patternNamed(name: String): PatternDeclaration {
        return members.filterIsInstance<PatternDeclaration>().single {
            it.name == name
        }
    }

}
