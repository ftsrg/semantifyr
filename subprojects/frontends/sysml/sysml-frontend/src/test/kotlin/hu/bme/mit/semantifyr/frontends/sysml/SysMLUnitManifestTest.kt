/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import hu.bme.mit.semantifyr.verifier.discovery.VerificationCaseDiscoverer
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name

class SysMLUnitManifestTest {

    private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
    private val loader = injector.getInstance(SemantifyrLoader::class.java)
    private val discoverer = injector.getInstance(VerificationCaseDiscoverer::class.java)

    private fun declaredCases(folder: Path): List<String> {
        val context = loader.startContext()
            .loadLibraries(Path("..", "models", "libraries", "default"))
            .loadModels(folder)
            .buildAndResolve()
        return discoverer.discover(context).map {
            it.qualifiedName.substringAfterLast("::")
        }
    }

    @Test
    fun `the manifest lists every folder and exactly the cases it declares`() {
        val declared = SysMLv2FrontendTestHelper.UNIT_ROOT.listDirectoryEntries().filter {
            it.isDirectory()
        }.associate {
            it.name to declaredCases(it).sorted()
        }

        val listed = CaseManifest.load(SysMLv2FrontendTestHelper.UNIT_ROOT).models.associate { model ->
            model.file to model.cases.map {
                it.name
            }.sorted()
        }

        assertThat(listed).isEqualTo(declared)
    }
}
