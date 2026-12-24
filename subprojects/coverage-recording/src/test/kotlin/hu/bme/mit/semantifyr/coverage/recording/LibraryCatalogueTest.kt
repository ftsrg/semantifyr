/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.recording

import hu.bme.mit.semantifyr.compiler.reader.SemantifyrLoader
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText

class LibraryCatalogueTest {

    @Test
    fun `classes of one name have feature contents and subclasses of their own`(@TempDir directory: Path) {
        directory.resolve("doors.semantifyr").writeText(
            """
            package doors

            abstract class Fitting

            class Lock : Fitting

            class Door {
                contains fitting: Fitting[0..1]
            }
            """.trimIndent(),
        )
        directory.resolve("windows.semantifyr").writeText(
            """
            package windows

            import doors

            class Bolt : Fitting

            class LongBolt : Bolt

            class Window {
                contains fitting: Fitting[0..1]
            }
            """.trimIndent(),
        )
        directory.resolve("gates.semantifyr").writeText(
            """
            package gates

            import doors

            class Bolt : Fitting

            class Window {
                contains fitting: Fitting[0..1]
            }
            """.trimIndent(),
        )
        val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
        val context = injector.getInstance(SemantifyrLoader::class.java).startContext().loadLibraries(directory).buildAndResolve()

        val elements = injector.getInstance(LibraryCatalogueProvider::class.java).getCatalogue(context.resourceSet).library.elements

        fun element(id: String): LibraryElement {
            return elements.single {
                it.id == id
            }
        }
        assertThat(element("doors::Door").featureContents).containsExactly(
            "doors::Door.fitting=nothing",
            "doors::Door.fitting=Lock",
            "doors::Door.fitting=gates::Bolt",
            "doors::Door.fitting=windows::Bolt",
            "doors::Door.fitting=LongBolt",
        )
        assertThat(element("gates::Bolt").featureContents).containsExactly(
            "doors::Fitting=gates::Bolt",
            "doors::Fitting/held-by=Door.fitting",
            "doors::Fitting/held-by=gates::Window.fitting",
            "doors::Fitting/held-by=windows::Window.fitting",
        )
        assertThat(element("windows::LongBolt").superclasses).containsExactly("windows::Bolt")
        assertThat(element("gates::Bolt").superclasses).containsExactly("doors::Fitting")
        assertThat(element("doors::Fitting").superclasses).isEmpty()
    }
}
