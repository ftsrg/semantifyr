/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.coverage.Library
import hu.bme.mit.semantifyr.coverage.recording.LibraryCatalogueBuilder
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.oxsts.lang.library.ClasspathBasedOxstsLibrary
import hu.bme.mit.semantifyr.oxsts.lang.utils.ResourceUriProvider
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.xtext.resource.FileExtensionProvider
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path

class SysMLLibraryCatalogueTest {

    private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()

    @TempDir
    lateinit var temporaryDirectory: Path

    // or the coverage files of the two launchers would not merge
    @Test
    fun `the bundled library and its own folder give one catalogue`() {
        val variant = SysMLv2Variant.Default
        val bundled = ClasspathBasedOxstsLibrary(injector.getInstance(FileExtensionProvider::class.java), injector.getInstance(ResourceUriProvider::class.java), javaClass.classLoader, variant.resourcePrefix, temporaryDirectory)

        val library = libraryIn(bundled.extractedLibraryPath)

        assertThat(library.files.map { it.path }).contains("States.semantifyr")
        assertThat(libraryIn(Path("..", "models", "libraries", "default"))).isEqualTo(library)
    }

    private fun libraryIn(path: Path): Library {
        val context = injector.getInstance(SemantifyrLoader::class.java)
            .startContext()
            .loadLibraries(path)
            .buildAndResolve()
        return injector.getInstance(LibraryCatalogueBuilder::class.java).build(context.resourceSet).library
    }
}
