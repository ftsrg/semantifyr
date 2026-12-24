/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.coverage

import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.ElementState
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.RecordedCase
import hu.bme.mit.semantifyr.coverage.stateOf

private val shapeNames = mapOf(
    "absent" to "no",
    "none" to "no",
    "default" to "the default",
    "written" to "a written",
    "one" to "one of",
    "several" to "several",
)

// texts name code between backticks
class LineNote(
    val summary: String,
    val details: List<String> = emptyList(),
)

class ReachingCases(
    val verb: String,
    val cases: List<RecordedCase>,
)

class SourceLine(
    val number: Int,
    val text: String,
    val state: ElementState?,
    val reachedBy: ReachingCases?,
    val notes: List<LineNote>,
)

class SourceFile(
    val path: String,
    val lines: List<SourceLine>,
)

class GapItem(
    val file: String,
    val line: Int,
    val text: String,
    val source: String? = null,
)

class GapGroup(
    val title: String,
    val meaning: String,
    val items: List<GapItem>,
    val count: Int = items.size,
)

class CoverageReport(
    val merged: MergedCoverage,
    private val sources: Map<String, List<String>>,
) {
    private val elements = merged.library.elements

    private val byId = elements.associateBy {
        it.id
    }

    private val states = elements.mapNotNull { element ->
        merged.stateOf(element)?.let {
            element.id to it
        }
    }.toMap()

    private val constructs = elements.filter {
        it.kind != ElementKind.Shape && it.kind != ElementKind.Branch
    }

    private val openBranches = elements.filter {
        it.kind == ElementKind.Branch && isOpen(it)
    }

    private val openShapes = elements.filter {
        it.kind == ElementKind.Shape && isOpen(it)
    }

    // by the feature, then by its shape, the shapes never together with it
    private val openCombinations = merged.openCombinations.flatMap {
        listOf(it.first to it.second, it.second to it.first)
    }.groupBy(
        {
            byId.getValue(it.first)
        },
        {
            byId.getValue(it.second)
        },
    ).entries.groupBy {
        it.key.owner
    }

    private val openSteps = merged.openSteps.groupBy(
        {
            it.statement
        },
        {
            byId.getValue(it.next)
        },
    )

    val files = merged.library.files.map {
        sourceFileOf(it.path)
    }

    val gaps = listOf(
        GapGroup(
            "Dead code",
            "No call reaches it from anything a test uses.",
            constructGaps(ElementState.NotReachable) {
                it.kind != ElementKind.Class
            },
        ),
        GapGroup(
            "Classes no test uses",
            "Neither a test nor anything it uses refers to them.",
            constructGaps(ElementState.NotReachable) {
                it.kind == ElementKind.Class
            },
        ),
        GapGroup("Never compiled", "Calls lead to it, and no test has the construct that needs it.", constructGaps(ElementState.NotCompiled)),
        GapGroup("Never run", "It is compiled into some test, and no reachable state performs it.", constructGaps(ElementState.NotRun)),
        GapGroup("Undecided", "Time ran out before it was known whether it can run.", constructGaps(ElementState.Undecided) + branchGaps(ElementState.Undecided)),
        GapGroup(
            "Branches never taken",
            "The statement is reached, and it never goes this way.",
            branchGaps(ElementState.NotCompiled) + branchGaps(ElementState.NotRun),
        ),
        GapGroup(
            "Shapes never seen",
            "No test has an instance like this. Its combinations are not counted before one does.",
            openShapes.map {
                GapItem(it.file, it.firstLine, "${shapeWords(it)}, in `${enclosingName(it)}`")
            },
        ),
        GapGroup(
            "Combinations never seen",
            "Each of the two occurs in some test, and never both in one instance.",
            openCombinations.map { (owner, shapes) ->
                val feature = byId.getValue(checkNotNull(owner))
                val count = shapes.sumOf {
                    it.value.size
                }
                GapItem(feature.file, feature.firstLine, "`${qualifiedName(feature)}`, $count open")
            }.sortedWith(compareBy({ it.file }, { it.line })),
            merged.openCombinations.size,
        ),
        GapGroup(
            "Steps never taken",
            "The second statement never runs in the step after the first.",
            merged.openSteps.map {
                val statement = byId.getValue(it.statement)
                GapItem(statement.file, statement.firstLine, "`${sourceOf(statement)}`, then `${sourceOf(byId.getValue(it.next))}`")
            },
        ),
    ).filter {
        it.items.isNotEmpty()
    }

    // a branch or a shape of what is itself in a gap is not told again
    private fun isOpen(element: LibraryElement): Boolean {
        return states[element.id]?.isGap == true && states[element.owner]?.isGap != true
    }

    private fun constructGaps(
        state: ElementState,
        accepts: (LibraryElement) -> Boolean = { true },
    ): List<GapItem> {
        return constructs.filter {
            states[it.id] == state && states[it.owner] != state && accepts(it)
        }.map {
            val source = if (it.kind == ElementKind.Statement) {
                sourceOf(it)
            } else {
                null
            }
            GapItem(it.file, it.firstLine, "`${qualifiedName(it)}`" + sizeWords(it), source)
        }
    }

    private fun branchGaps(state: ElementState): List<GapItem> {
        return openBranches.filter {
            states[it.id] == state
        }.map {
            GapItem(it.file, it.firstLine, "`${it.name}`", sourceOf(it))
        }
    }

    private fun sizeWords(element: LibraryElement): String {
        val statements = constructs.count { inner ->
            inner.kind == ElementKind.Statement && generateSequence(inner.owner) {
                byId[it]?.owner
            }.any {
                it == element.id
            }
        }
        return if (statements == 0) {
            ""
        } else {
            ", with ${counted(statements, "statement")}"
        }
    }

    private fun sourceFileOf(path: String): SourceFile {
        val declared = constructs.filter {
            it.file == path
        }
        val inFile = elements.filter {
            it.file == path
        }.groupBy {
            it.firstLine
        }
        val lines = sources.getValue(path).mapIndexed { index, text ->
            val number = index + 1
            val decisive = decisiveElement(declared, number, text)
            SourceLine(
                number,
                text,
                decisive?.let {
                    states[it.id]
                },
                decisive?.let {
                    reachingCases(it)
                },
                inFile[number].orEmpty().let {
                    notesOf(it)
                },
            )
        }
        return SourceFile(path, lines)
    }

    private fun decisiveElement(
        declared: List<LibraryElement>,
        line: Int,
        text: String,
    ): LibraryElement? {
        if (text.trim().startsWith("//") || text.none { it.isLetterOrDigit() }) {
            return null
        }
        val starting = declared.filter {
            it.firstLine == line
        }
        val candidates = starting.ifEmpty {
            listOfNotNull(
                declared.filter {
                    line in it.firstLine..it.lastLine
                }.minByOrNull {
                    it.lastLine - it.firstLine
                },
            ).filter {
                it.kind != ElementKind.Class
            }
        }
        return candidates.filter {
            it.id in states
        }.minByOrNull {
            states.getValue(it.id)
        }
    }

    private fun reachingCases(element: LibraryElement): ReachingCases? {
        val time = merged.times.lastOrNull {
            element.countsAt(it) && merged.isCovered(element.id, it)
        } ?: return null
        val verb = when (time) {
            CoverageTime.Static -> "Reached"
            CoverageTime.CompileTime -> "Compiled"
            CoverageTime.VerificationTime -> "Run"
        }
        return ReachingCases(verb, merged.casesCovering(element.id, time))
    }

    private fun notesOf(starting: List<LibraryElement>): List<LineNote> {
        return buildList {
            for (element in starting) {
                if (element in openBranches) {
                    val words = if (states[element.id] == ElementState.Undecided) {
                        "undecided"
                    } else {
                        "never taken"
                    }
                    add(LineNote("`${element.name}` $words"))
                }
                val shapes = openShapes.filter {
                    it.owner == element.id
                }
                if (shapes.isNotEmpty()) {
                    add(
                        LineNote(
                            "never seen: ${shapes.joinToString(", ") {
                                shapeWords(it)
                            }}",
                        ),
                    )
                }
                val combinations = openCombinations[element.id].orEmpty()
                if (combinations.isNotEmpty()) {
                    val count = combinations.sumOf {
                        it.value.size
                    }
                    add(
                        LineNote(
                            counted(count, "combination") + " never seen",
                            combinations.map { (shape, others) ->
                                "${shapeWords(shape)}, never together with ${shapesWords(others)}"
                            },
                        ),
                    )
                }
                val next = openSteps[element.id].orEmpty()
                if (next.isNotEmpty()) {
                    add(
                        LineNote(
                            counted(next.size, "next step") + " never taken",
                            next.map {
                                "`${sourceOf(it)}` in `${enclosingName(it)}`"
                            },
                        ),
                    )
                }
            }
        }
    }

    // "no `guard`, `Signal` or `Timer` as `trigger`"
    private fun shapesWords(shapes: List<LibraryElement>): String {
        val (common, classes) = shapes.partition {
            it.name in shapeNames || byId.getValue(checkNotNull(it.owner)).kind == ElementKind.Class
        }
        val ofClasses = classes.groupBy {
            byId.getValue(checkNotNull(it.owner))
        }.map { (feature, filling) ->
            "${filling.joinToString(" or ") { "`${it.name}`" }} as `${feature.name}`"
        }
        return (
            common.map {
                shapeWords(it)
            } + ofClasses
            ).joinToString(", ")
    }

    private fun shapeWords(shape: LibraryElement): String {
        val owner = byId.getValue(checkNotNull(shape.owner))
        if (owner.kind == ElementKind.Class) {
            return "being a `${shape.name}`"
        }
        val words = shapeNames[shape.name] ?: return "`${shape.name}` as `${owner.name}`"
        return "$words `${owner.name}`"
    }

    private fun qualifiedName(element: LibraryElement): String {
        return namedChain(element).joinToString(".")
    }

    private fun enclosingName(element: LibraryElement): String {
        val enclosing = byId.getValue(checkNotNull(element.owner))
        return namedChain(enclosing).first()
    }

    private fun namedChain(element: LibraryElement): List<String> {
        return generateSequence(element) { inner ->
            inner.owner?.let {
                byId[it]
            }
        }.filter {
            it.kind != ElementKind.Statement
        }.map {
            it.name
        }.toList().reversed()
    }

    private fun sourceOf(element: LibraryElement): String {
        return sources.getValue(element.file)[element.firstLine - 1].trim().removeSuffix("{").trim()
    }
}

fun counted(count: Int, noun: String): String {
    return if (count == 1) {
        "1 $noun"
    } else {
        "$count ${noun}s"
    }
}
