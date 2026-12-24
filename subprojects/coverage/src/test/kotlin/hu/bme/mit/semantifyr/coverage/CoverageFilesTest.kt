/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.writeText

class CoverageFilesTest {

    @TempDir
    lateinit var directory: Path

    private val library = libraryOf(
        listOf(
            LibraryFile("Doors.semantifyr", "1"),
        ),
        listOf(
            LibraryElement("Door", ElementKind.Class, "Door", "Doors.semantifyr", 1, 9, shapes = listOf("Door.lock=absent")),
            LibraryElement("Door.lock", ElementKind.Feature, "lock", "Doors.semantifyr", 2, 2, owner = "Door"),
            LibraryElement("Door.lock=absent", ElementKind.Shape, "absent", "Doors.semantifyr", 2, 2, owner = "Door.lock", decidedAt = CoverageTime.CompileTime),
            LibraryElement("Door.open:1", ElementKind.Statement, "opened := true", "Doors.semantifyr", 4, 4, owner = "Door"),
            LibraryElement("Door.close:1", ElementKind.Statement, "opened := false", "Doors.semantifyr", 7, 7, owner = "Door"),
        ),
    )

    @Test
    fun `a written file is read back unchanged`() {
        val file = CoverageFile(
            library,
            CaseCoverage(
                "doors::Opens",
                "doors.semantifyr",
                mapOf(
                    CoverageTime.Static to setOf("Door", "Door.open:1", "Door.close:1"),
                    CoverageTime.CompileTime to setOf("Door", "Door.lock=absent", "Door.open:1", "Door.close:1"),
                    CoverageTime.VerificationTime to setOf("Door.open:1"),
                ),
                unknown = setOf("Door.close:1"),
                combinations = emptySet(),
                steps = StepCoverage(
                    possible = setOf(Step("Door.open:1", "Door.close:1")),
                    covered = emptySet(),
                    unknown = setOf(Step("Door.open:1", "Door.close:1")),
                ),
            ),
        )
        val path = directory.resolve(COVERAGE_FILE_NAME)

        writeCoverageFile(path, file)

        assertThat(readCoverageFile(path)).isEqualTo(file)
    }

    @Test
    fun `a file of another version is refused for its version, whatever else it holds`() {
        val path = directory.resolve(COVERAGE_FILE_NAME)
        path.writeText("""{"version": 99, "elsewhere": true}""")

        assertThatThrownBy {
            readCoverageFile(path)
        }.isInstanceOf(CoverageException::class.java).hasMessageContaining("99")
    }

    @Test
    fun `a file that is no coverage file is refused`() {
        val path = directory.resolve(COVERAGE_FILE_NAME)
        for (content in listOf("not json", "[]", """{"version": 1}""")) {
            path.writeText(content)

            assertThatThrownBy {
                readCoverageFile(path)
            }.isInstanceOf(CoverageException::class.java).hasMessageContaining(path.toString())
        }
    }

    @Test
    fun `a file that covers an element its library does not list is refused`() {
        val path = directory.resolve(COVERAGE_FILE_NAME)
        writeCoverageFile(
            path,
            CoverageFile(library, CaseCoverage("doors::Opens", "doors.semantifyr", mapOf(CoverageTime.Static to setOf("Window")))),
        )

        assertThatThrownBy {
            readCoverageFile(path)
        }.isInstanceOf(CoverageException::class.java).hasMessageContaining("Window")
    }

    private fun writeCase(folder: String, vararg covered: Pair<CoverageTime, Set<String>>): Path {
        val path = directory.resolve(folder).createDirectories().resolve(COVERAGE_FILE_NAME)
        writeCoverageFile(path, CoverageFile(library, CaseCoverage("doors::Opens", "doors.semantifyr", mapOf(*covered))))
        return path
    }

    @Test
    fun `a folder is a suite of all files below it, and so is the folder of a file given alone`() {
        writeCase("unit/first")
        writeCase("unit/second")
        val alone = writeCase("alone")

        val suites = readSuites(listOf(directory.resolve("unit"), alone))

        assertThat(
            suites.map {
                it.suite.name
            },
        ).containsExactly("unit", "unit", "alone")
    }

    @Test
    fun `what would mix two suites or count a case twice is refused`() {
        val file = writeCase("first/unit")
        writeCase("second/unit")
        val empty = directory.resolve("empty").createDirectories()

        for (recorded in listOf(listOf(file, file.parent), listOf(file.parent, directory.resolve("second/unit")), listOf(empty))) {
            assertThatThrownBy {
                readSuites(recorded)
            }.isInstanceOf(CoverageException::class.java)
        }
    }

    @Test
    fun `a file that covers an element later and misses it earlier is refused`() {
        val file = writeCase("unit", CoverageTime.Static to emptySet(), CoverageTime.CompileTime to setOf("Door.open:1"))

        assertThatThrownBy {
            readSuites(listOf(file))
        }.isInstanceOf(CoverageException::class.java).hasMessageContainingAll(file.toString(), "Door.open:1")
    }

    @Test
    fun `the fingerprint follows the content and the relative paths, not the folder or the order`() {
        val first = writeLibrary("first", "class Door", "class Lock")
        val copy = writeLibrary("copy", "class Door", "class Lock")
        val changed = writeLibrary("changed", "class Door", "class Key")

        assertThat(first.map { it.path }).containsExactly("Doors.semantifyr", "parts/Locks.semantifyr")
        assertThat(fingerprintOf(copy.reversed())).isEqualTo(fingerprintOf(first))
        assertThat(fingerprintOf(changed)).isNotEqualTo(fingerprintOf(first))
    }

    private fun writeLibrary(
        name: String,
        doors: String,
        locks: String,
    ): List<LibraryFile> {
        val root = directory.resolve(name)
        root.resolve("parts").createDirectories()
        root.resolve("Doors.semantifyr").writeText(doors)
        root.resolve("parts/Locks.semantifyr").writeText(locks)
        return listOf("Doors.semantifyr", "parts/Locks.semantifyr").map {
            libraryFileOf(root, root.resolve(it))
        }
    }

    @Test
    fun `times are written by the names the command line uses`() {
        val path = directory.resolve(COVERAGE_FILE_NAME)
        writeCoverageFile(
            path,
            CoverageFile(library, CaseCoverage("doors::Opens", "doors.semantifyr", CoverageTime.entries.associateWith { emptySet() })),
        )

        assertThat(path.readText()).contains("\"static\"", "\"compile-time\"", "\"verification-time\"")
    }
}
