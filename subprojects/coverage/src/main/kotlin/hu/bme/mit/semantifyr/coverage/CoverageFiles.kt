/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.nio.file.Path
import kotlin.io.path.isDirectory
import kotlin.io.path.name
import kotlin.io.path.readText
import kotlin.io.path.walk
import kotlin.io.path.writeText

const val COVERAGE_FILE_NAME = "coverage.json"

const val COVERAGE_FILE_VERSION = 1

const val MUTATION_FILE_NAME = "mutation.json"

const val MUTATION_FILE_VERSION = 1

class CoverageException(
    message: String,
    cause: Throwable? = null,
) : Exception(message, cause)

fun writeCoverageFile(
    path: Path,
    coverageFile: CoverageFile,
) {
    path.writeText(Json.encodeToString(coverageFile))
}

fun writeMutationFile(
    path: Path,
    mutationFile: MutationFile,
) {
    path.writeText(Json.encodeToString(mutationFile))
}

fun readCoverageFile(path: Path): CoverageFile {
    val coverageFile = readVersioned<CoverageFile>(path, COVERAGE_FILE_VERSION)
    checkListed(path, namedElements(coverageFile.case), coverageFile.library.elements.map(LibraryElement::id))
    return coverageFile
}

fun readMutationFile(path: Path): MutationFile {
    val mutationFile = readVersioned<MutationFile>(path, MUTATION_FILE_VERSION)
    checkListed(path, mutationFile.case.contained + mutationFile.case.notCompilable, mutationFile.mutants.map(Mutant::id))
    return mutationFile
}

private inline fun <reified T> readVersioned(path: Path, expectedVersion: Int): T {
    try {
        val content = Json.parseToJsonElement(path.readText())
        val version = content.jsonObject["version"]?.jsonPrimitive?.int
        if (version != expectedVersion) {
            throw CoverageException("$path has version $version, and this Semantifyr reads version $expectedVersion.")
        }
        return Json.decodeFromJsonElement<T>(content)
    } catch (exception: SerializationException) {
        throw CoverageException("$path cannot be read: ${exception.message}", exception)
    } catch (exception: IllegalArgumentException) {
        throw CoverageException("$path cannot be read: ${exception.message}", exception)
    }
}

private fun checkListed(
    path: Path,
    named: Set<String>,
    listed: List<String>,
) {
    val unlisted = named - listed.toSet()
    if (unlisted.isNotEmpty()) {
        throw CoverageException("$path names what its catalogue does not list: ${unlisted.joinToString(", ")}")
    }
}

private fun namedElements(case: CaseCoverage): Set<String> {
    return buildSet {
        case.covered.values.forEach(::addAll)
        addAll(case.unknown)
        for (featurePair in case.featurePairs.orEmpty()) {
            add(featurePair.first)
            add(featurePair.second)
        }
        val steps = case.steps
        if (steps != null) {
            for (step in steps.possible + steps.covered + steps.unknown) {
                add(step.operation)
                add(step.next)
            }
        }
    }
}

class SuiteFile<T>(
    val suite: Path,
    val path: Path,
    val file: T,
)

class SuiteFiles(
    val coverage: List<SuiteFile<CoverageFile>>,
    val mutation: List<SuiteFile<MutationFile>>,
)

fun readSuites(recorded: List<Path>): SuiteFiles {
    val paths = recorded.flatMap {
        pathsIn(it.toRealPath())
    }
    if (paths.distinctBy { it.path }.size < paths.size) {
        throw CoverageException("A file is given twice.")
    }
    val (mutation, coverage) = paths.partition {
        it.path.name == MUTATION_FILE_NAME
    }
    return SuiteFiles(
        filesOf(coverage, ::readRefinedCoverageFile),
        filesOf(mutation, ::readMutationFile),
    )
}

private class SuitePath(
    val suite: Path,
    val path: Path,
)

private fun pathsIn(path: Path): List<SuitePath> {
    val suite = if (path.isDirectory()) {
        path
    } else {
        path.parent
    }
    val files = path.walk().filter {
        it == path || it.name == COVERAGE_FILE_NAME || it.name == MUTATION_FILE_NAME
    }.sorted().toList()
    if (files.isEmpty()) {
        throw CoverageException("The folder '$path' holds no $COVERAGE_FILE_NAME and no $MUTATION_FILE_NAME.")
    }
    return files.map {
        SuitePath(suite, it)
    }
}

private fun <T> filesOf(paths: List<SuitePath>, read: (Path) -> T): List<SuiteFile<T>> {
    val suites = paths.map {
        it.suite
    }.distinct()
    if (suites.distinctBy { it.name }.size < suites.size) {
        throw CoverageException("Two suites have the same folder name, and would mix: ${suites.joinToString(", ")}")
    }
    return paths.map {
        SuiteFile(it.suite, it.path, read(it.path))
    }
}

private fun readRefinedCoverageFile(path: Path): CoverageFile {
    val file = readCoverageFile(path)
    val violation = refinementViolations(file).firstOrNull()
    if (violation != null) {
        throw CoverageException("$path covers ${violation.element} at ${violation.coveredAt.wireName} and misses it at ${violation.missingAt.wireName}, so its measurement is wrong.")
    }
    return file
}
