/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

private const val IDENTIFIER = """(?:\w+|'[^'\r\n]*')"""
private const val QUALIFIED_NAME = """$IDENTIFIER(?:\s*::\s*$IDENTIFIER)*"""

private val commentsAndStrings = Regex("""//.*|/\*[\s\S]*?\*/|"[^"\r\n]*"""")
private val classHeader = Regex("""\bclass\s+($IDENTIFIER)(?:\s*:\s*($QUALIFIED_NAME(?:\s*,\s*$QUALIFIED_NAME)*))?""")

class ClassHierarchy(
    library: Library,
    sources: Map<String, List<String>>,
) {
    private val classes = library.elements.filter {
        it.kind == ElementKind.Class
    }

    private val superclasses = classes.associate {
        it.id to superclassesOf(it, sources.getValue(it.file))
    }

    private val concreteSubclasses = classes.associate { declaration ->
        declaration.id to classes.filter {
            it.notMeasured == null && declaration.id in lineageOf(it.id)
        }.mapTo(mutableSetOf()) {
            it.id
        }
    }

    val generalFirst = compareByDescending<LibraryElement> {
        concreteSubclassesOf(it).size
    }.thenBy {
        lineageOf(it.id).size
    }

    fun concreteSubclassesOf(declaration: LibraryElement): Set<String> {
        return concreteSubclasses.getValue(declaration.id)
    }

    fun commonClassOrNull(concreteClasses: Set<String>): LibraryElement? {
        if (concreteClasses.isEmpty()) {
            return null
        }
        return classes.filter {
            concreteSubclassesOf(it).containsAll(concreteClasses)
        }.maxWithOrNull(generalFirst)
    }

    private fun lineageOf(id: String): Set<String> {
        return setOf(id) + superclasses.getValue(id).flatMap(::lineageOf)
    }

    private fun superclassesOf(declaration: LibraryElement, lines: List<String>): List<String> {
        val text = lines.subList(declaration.firstLine - 1, declaration.lastLine).joinToString("\n").replace(commentsAndStrings, "")
        val header = classHeader.findAll(text).firstOrNull {
            it.groupValues[1].trim('\'') == declaration.name
        }
        val names = header?.groupValues?.get(2).orEmpty().split(",").map {
            it.replace(Regex("""[\s']"""), "")
        }
        return names.mapNotNull {
            classNamedOrNull(it, declaration.id.substringBeforeLast("::"))
        }
    }

    private fun classNamedOrNull(name: String, packageName: String): String? {
        val candidates = classes.map {
            it.id
        }
        return listOf(name, "$packageName::$name").firstOrNull(candidates::contains) ?: classes.firstOrNull {
            it.name == name
        }?.id
    }
}
