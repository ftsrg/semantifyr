/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import kotlinx.serialization.json.Json
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.name
import kotlin.io.path.writeText

class CoverageFilesTest {

    @TempDir
    lateinit var directory: Path

    private val library = libraryOf(
        listOf(
            LibraryFile("Doors.semantifyr", "1"),
        ),
        listOf(
            LibraryElement("Door", ElementKind.Class, "Door", "Doors.semantifyr", 1, 9, featureContents = listOf("Door.lock=nothing")),
            LibraryElement("Door.lock", ElementKind.Feature, "lock", "Doors.semantifyr", 2, 2, owner = "Door"),
            LibraryElement("Door.lock=nothing", ElementKind.FeatureContent, "nothing", "Doors.semantifyr", 2, 2, owner = "Door.lock", decidedAt = CoverageTime.CompileTime),
            LibraryElement("Door.open:1", ElementKind.Operation, "opened := true", "Doors.semantifyr", 4, 4, owner = "Door"),
            LibraryElement("Door.close:1", ElementKind.Operation, "opened := false", "Doors.semantifyr", 7, 7, owner = "Door"),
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
                    CoverageTime.CompileTime to setOf("Door", "Door.lock=nothing", "Door.open:1", "Door.close:1"),
                    CoverageTime.VerificationTime to setOf("Door.open:1"),
                ),
                unknown = setOf("Door.close:1"),
                featurePairs = emptySet(),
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
            suites.coverage.map {
                it.suite.name
            },
        ).containsExactly("unit", "unit", "alone")
    }

    private fun writeMutation(folder: String): Path {
        val path = directory.resolve(folder).createDirectories().resolve(MUTATION_FILE_NAME)
        val mutant = Mutant("Door.open:1/removed", MutantKind.Removed, "Door.open:1", "opened := true", null, "Doors.semantifyr", 4, 4)
        val case = CaseMutation("doors::Opens", "doors.semantifyr", setOf(mutant.id), setOf(mutant.id), emptySet(), emptySet())
        writeMutationFile(path, MutationFile(library.fingerprint, listOf(mutant), case))
        return path
    }

    @Test
    fun `the coverage and the mutants of one suite may lie in two folders of its name`() {
        writeCase("covered/unit")
        writeMutation("mutated/unit")

        val suites = readSuites(listOf(directory.resolve("covered/unit"), directory.resolve("mutated/unit")))

        assertThat(suites.coverage.single().suite.name).isEqualTo("unit")
        assertThat(suites.mutation.single().suite.name).isEqualTo("unit")
        assertThat(suites.mutation.single().file).isEqualTo(readMutationFile(directory.resolve("mutated/unit/$MUTATION_FILE_NAME")))
    }

    @Test
    fun `what would mix two suites or count a case twice is refused`() {
        val file = writeCase("first/unit")
        writeCase("second/unit")
        val empty = directory.resolve("empty").createDirectories()
        val mutated = writeMutation("first/mutated").parent
        val otherMutated = writeMutation("second/mutated").parent

        for (recorded in listOf(listOf(file, file.parent), listOf(file.parent, directory.resolve("second/unit")), listOf(empty), listOf(mutated, otherMutated))) {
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
        }.isInstanceOf(CoverageException::class.java).hasMessageContainingAll(file.toRealPath().toString(), "Door.open:1")
    }

    @Test
    fun `the fingerprint follows the content and the relative paths, not the folder, the order, or the line endings`() {
        val first = writeLibrary("first", "class Door\n", "class Lock\n")
        val copy = writeLibrary("copy", "class Door\r\n", "class Lock\r\n")
        val changed = writeLibrary("changed", "class Door\n", "class Key\n")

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
        assertThat(CoverageTime.entries).allSatisfy {
            assertThat(Json.encodeToString(it)).isEqualTo("\"${it.wireName}\"")
        }
    }
}
