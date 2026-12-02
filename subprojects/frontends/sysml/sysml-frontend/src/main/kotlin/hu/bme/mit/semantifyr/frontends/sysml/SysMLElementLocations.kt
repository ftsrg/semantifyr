/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml

import hu.bme.mit.semantifyr.compiler.pipeline.patterns.PatternViolationException
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.eclipse.emf.ecore.EObject
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.readText

@Serializable
private class SysMLNameMap(
    val entries: List<SysMLNameEntry>,
)

@Serializable
private class SysMLNameEntry(
    val sysml: String,
    val oxsts: String,
)

private val nameMapFormat = Json {
    ignoreUnknownKeys = true
}

// a library error is located on the declaration the mapper emitted, which the name map traces to its SysML element
class SysMLElementLocations(
    private val sourcePath: Path,
    nameMapPath: Path,
) {

    private val elements: Map<String, String> = if (nameMapPath.exists()) {
        nameMapFormat.decodeFromString<SysMLNameMap>(nameMapPath.readText()).entries.associate {
            it.oxsts to it.sysml
        }
    } else {
        emptyMap()
    }

    fun relocate(exception: PatternViolationException): PatternViolationException {
        val violations = exception.violations.map { violation ->
            val element = oxstsPathOf(violation.location)?.let {
                elements[it]
            }
            if (element == null) {
                violation
            } else {
                violation.locatedAt("${sourcePath.fileName}: $element: ")
            }
        }
        return PatternViolationException(violations)
    }

    // the mapper's path of a declaration: its class, then the features it is nested in
    private fun oxstsPathOf(location: EObject): String? {
        val names = ArrayDeque<String>()
        var current: EObject? = location
        while (current is FeatureDeclaration) {
            names.addFirst(current.name)
            current = current.eContainer()
        }
        if (current !is ClassDeclaration) {
            return null
        }
        names.addFirst(current.name)
        return names.joinToString(".")
    }

}
