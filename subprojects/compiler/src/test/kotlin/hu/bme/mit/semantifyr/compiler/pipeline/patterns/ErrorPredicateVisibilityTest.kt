/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import com.google.inject.Provider
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.util.EcoreUtil
import org.eclipse.xtext.resource.XtextResourceSet
import org.eclipse.xtext.testing.util.ParseHelper
import org.junit.jupiter.api.Test

@InjectWithOxsts
class ErrorPredicateVisibilityTest {

    @Inject
    private lateinit var parseHelper: ParseHelper<OxstsModelPackage>

    @Inject
    private lateinit var resourceSetProvider: Provider<XtextResourceSet>

    @Inject
    private lateinit var errorPredicateVisibility: ErrorPredicateVisibility

    private val sources = listOf(
        """
            package test::deep

            class Deep
        """.trimIndent(),
        """
            package test::middle

            import test::deep

            class Middle
        """.trimIndent(),
        """
            package test::classes

            class Part
        """.trimIndent(),
        """
            package test::unrelated

            class Unrelated
        """.trimIndent(),
        """
            package test::model

            import test::middle

            class Case {
                contains part: test::classes::Part
            }
        """.trimIndent(),
    )

    @Test
    fun `the case's package reaches the packages of its imports transitively`() {
        val packages = parseAll()

        val visible = errorPredicateVisibility.visiblePackageFiles(caseOf(packages), emptySet())

        assertThat(visible).contains(packages.getValue("test::model"), packages.getValue("test::middle"), packages.getValue("test::deep"))
        assertThat(visible).doesNotContain(packages.getValue("test::classes"), packages.getValue("test::unrelated"))
    }

    @Test
    fun `the package declaring the class of an instance is visible without an import`() {
        val packages = parseAll()
        val part = packages.getValue("test::classes").declarations.single() as ClassDeclaration

        val visible = errorPredicateVisibility.visiblePackageFiles(caseOf(packages), setOf(part))

        assertThat(visible).contains(packages.getValue("test::classes"))
        assertThat(visible).doesNotContain(packages.getValue("test::unrelated"))
    }

    private fun parseAll(): Map<String, OxstsModelPackage> {
        val resourceSet = resourceSetProvider.get()
        val packages = sources.mapIndexed { index, source ->
            parseHelper.parse(source, URI.createURI("package$index.semantifyr"), resourceSet)
        }
        EcoreUtil.resolveAll(resourceSet)
        return packages.associateBy {
            it.name
        }
    }

    private fun caseOf(packages: Map<String, OxstsModelPackage>): ClassDeclaration {
        return packages.getValue("test::model").declarations.single() as ClassDeclaration
    }

}
