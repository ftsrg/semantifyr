/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.LocatedDiagnostic
import hu.bme.mit.semantifyr.compiler.LocatedDiagnosticException
import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.frontends.sysml.wrapper.SysMLElement
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement
import hu.bme.mit.semantifyr.verifier.ReportWarning
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.emf.ecore.EObject
import org.eclipse.xtext.EcoreUtil2
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

class SysMLDiagnosticRelocatorTest {

    private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()

    @TempDir
    lateinit var temporaryDirectory: Path

    private val model = """
        package semantifyr::sysml::model

        class Machine

        class Case {
            contains system: Machine
            contains spare: Machine
        }
    """.trimIndent()

    private val sysmlElements = mapOf(
        "semantifyr::sysml::model::Case::system" to SysMLElement("Case::system"),
        "semantifyr::sysml::model::Machine" to SysMLElement("Machine", "parts/machine.sysml"),
    )

    private class Diagnostic(
        override val location: EObject,
        override val description: String,
    ) : LocatedDiagnostic

    @Test
    fun `each diagnostic is shown on its SysML element, or at its location without one`() {
        val elements = elementsByName()
        val exception = LocatedDiagnosticException(
            listOf(
                Diagnostic(elements.getValue("system"), "first"),
                Diagnostic(elements.getValue("Machine"), "second"),
                Diagnostic(elements.getValue("spare"), "third"),
            ),
        )

        val relocated = relocator().relocate(exception)

        assertThat(relocated.message).isEqualTo("model.sysml: Case::system: first\nparts/machine.sysml: Machine: second\n${SourceLocation.prefixFor(elements.getValue("spare"))}third")
        assertThat(relocated.diagnostics).isEqualTo(exception.diagnostics)
    }

    @Test
    fun `each warning is moved to its SysML element, or stays without one`() {
        val warnings = listOf(
            ReportWarning("first", "model.semantifyr:6", "semantifyr::sysml::model::Case::system"),
            ReportWarning("second", "model.semantifyr:3", "semantifyr::sysml::model::Machine"),
            ReportWarning("third", "model.semantifyr:7", "semantifyr::sysml::model::Case::spare"),
            ReportWarning("fourth", "model.semantifyr:5", null),
        )

        val relocated = relocator().relocate(warnings)

        assertThat(
            relocated.map {
                it.text
            },
        ).containsExactly(
            "model.sysml: Case::system: first",
            "parts/machine.sysml: Machine: second",
            "model.semantifyr:7: third",
            "model.semantifyr:5: fourth",
        )
    }

    private fun relocator(): SysMLDiagnosticRelocator {
        return SysMLDiagnosticRelocator(Path.of("model.sysml"), injector.getInstance(OxstsQualifiedNameProvider::class.java)) { names ->
            names.map {
                sysmlElements[it]
            }
        }
    }

    private fun elementsByName(): Map<String, NamedElement> {
        val modelPath = temporaryDirectory.resolve("model.semantifyr")
        modelPath.writeText(model)
        val context = injector.getInstance(SemantifyrLoader::class.java).startContext()
            .loadModelPaths(listOf(modelPath))
            .buildAndResolve()
        return context.modelResources.flatMap {
            EcoreUtil2.eAllOfType(it.contents.single(), NamedElement::class.java)
        }.filter {
            it.name != null
        }.associateBy {
            it.name
        }
    }
}
