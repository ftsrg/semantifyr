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

fun readCoverageFile(path: Path): CoverageFile {
    val coverageFile = try {
        val content = Json.parseToJsonElement(path.readText())
        val version = content.jsonObject["version"]?.jsonPrimitive?.int
        if (version != COVERAGE_FILE_VERSION) {
            throw CoverageException("$path has version $version, and this Semantifyr reads version $COVERAGE_FILE_VERSION.")
        }
        Json.decodeFromJsonElement<CoverageFile>(content)
    } catch (exception: SerializationException) {
        throw CoverageException("$path is not a coverage file: ${exception.message}", exception)
    } catch (exception: IllegalArgumentException) {
        throw CoverageException("$path is not a coverage file: ${exception.message}", exception)
    }
    val unlisted = unlistedElements(coverageFile)
    if (unlisted.isNotEmpty()) {
        throw CoverageException("$path covers elements its library does not list: ${unlisted.joinToString(", ")}")
    }
    return coverageFile
}

private fun unlistedElements(coverageFile: CoverageFile): Set<String> {
    val case = coverageFile.case
    val named = buildSet {
        case.covered.values.forEach(::addAll)
        addAll(case.unknown)
        for (combination in case.combinations.orEmpty()) {
            add(combination.first)
            add(combination.second)
        }
        val steps = case.steps
        if (steps != null) {
            for (step in steps.possible + steps.covered + steps.unknown) {
                add(step.statement)
                add(step.next)
            }
        }
    }
    return named - coverageFile.library.elements.map {
        it.id
    }.toSet()
}

class SuiteFile(
    val suite: Path,
    val path: Path,
    val file: CoverageFile,
)

fun readSuites(recorded: List<Path>): List<SuiteFile> {
    val suiteFiles = recorded.flatMap {
        readSuite(it.toRealPath())
    }
    if (suiteFiles.distinctBy { it.path }.size < suiteFiles.size) {
        throw CoverageException("A coverage file is given twice.")
    }
    val suites = suiteFiles.map {
        it.suite
    }.distinct()
    if (suites.distinctBy { it.name }.size < suites.size) {
        throw CoverageException("Two suites have the same folder name, and would mix: ${suites.joinToString(", ")}")
    }
    return suiteFiles
}

private fun readSuite(path: Path): List<SuiteFile> {
    val suite = if (path.isDirectory()) {
        path
    } else {
        path.parent
    }
    val files = path.walk().filter {
        it == path || it.name == COVERAGE_FILE_NAME
    }.sorted().toList()
    if (files.isEmpty()) {
        throw CoverageException("The folder '$path' holds no $COVERAGE_FILE_NAME.")
    }
    return files.map {
        val file = readCoverageFile(it)
        val violation = refinementViolations(file).firstOrNull()
        if (violation != null) {
            throw CoverageException("$it covers ${violation.element} at ${violation.coveredAt.wireName} and misses it at ${violation.missingAt.wireName}, so its measurement is wrong.")
        }
        SuiteFile(suite, it, file)
    }
}
