/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.coverage

import hu.bme.mit.semantifyr.coverage.Combination
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.ElementState
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.RecordedCase
import hu.bme.mit.semantifyr.coverage.ShapeAspect
import hu.bme.mit.semantifyr.coverage.ShapeFamily
import hu.bme.mit.semantifyr.coverage.stateOf

private val shapeNames = mapOf(
    "absent" to "no",
    "none" to "no",
    "default" to "the default",
    "written" to "a written",
    "one" to "one",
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
    val details: List<String> = emptyList(),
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

    // a class that is no instance's class is a gap of its own
    private val openShapes = elements.filter {
        it.kind == ElementKind.Shape && !isOwnClass(it) && isOpen(it)
    }

    private val combinations = OpenCombinations(merged)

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
            openBranches.count {
                states[it.id] != ElementState.Undecided
            },
        ),
        GapGroup(
            "Shapes never seen",
            "No test has an instance like this. Its combinations are not counted before one does.",
            openShapes.groupBy {
                it.family
            }.map { (family, shapes) ->
                val owner = ownerOf(family)
                val instance = when (family.aspect) {
                    ShapeAspect.Content -> ", in `${enclosingName(owner)}`"
                    ShapeAspect.Referrers -> ""
                    ShapeAspect.Holder -> ", for a `${owner.name}`"
                }
                GapItem(owner.file, owner.firstLine, "${shapesWords(shapes)}$instance")
            },
            openShapes.size,
        ),
        combinationGroup("Combinations never seen", "Each of the two occurs in some test, and no instance has both.", CombinationKind.Present),
        combinationGroup("Combinations with nothing", "No instance has both, and one of the two is a feature left empty or at its default, or a reference that nothing makes.", CombinationKind.Empty),
        combinationGroup("Combinations that may be impossible", "Both occur in most cases, and still never in one instance.", CombinationKind.Common),
        GapGroup(
            "Steps never taken",
            "One statement never runs in the step before the other.",
            elements.filter {
                it.id in openSteps
            }.map {
                GapItem(it.file, it.firstLine, "`${sourceOf(it)}` in `${enclosingName(it)}`, never before ${nextWords(it).joinToString(", ")}")
            },
            merged.openSteps.size,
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
        }.groupBy {
            byId.getValue(checkNotNull(it.owner))
        }.map { (statement, branches) ->
            val names = branches.joinToString(" or ") {
                "`${it.name}`"
            }
            GapItem(statement.file, statement.firstLine, "$names, in `${qualifiedName(statement)}`", sourceOf(statement))
        }
    }

    private fun sizeWords(element: LibraryElement): String {
        val statements = constructs.count { inner ->
            inner.kind == ElementKind.Statement && states[inner.id] == states[element.id] && generateSequence(inner.owner) {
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
                            "never seen: ${shapesWords(shapes)}",
                        ),
                    )
                }
                val open = combinations.of(CombinationKind.Present).filter { combination ->
                    element.id == byId.getValue(combination.first).owner || element.id == byId.getValue(combination.second).owner
                }
                if (open.isNotEmpty()) {
                    val details = combinationLines(open) {
                        it.owner == element.id
                    }
                    add(LineNote(counted(open.size, "combination") + " never seen", details))
                }
                val next = openSteps[element.id].orEmpty()
                if (next.isNotEmpty()) {
                    add(
                        LineNote(
                            counted(next.size, "next step") + " never taken",
                            nextWords(element),
                        ),
                    )
                }
            }
        }
    }

    private fun combinationGroup(
        title: String,
        meaning: String,
        kind: CombinationKind,
    ): GapGroup {
        val open = combinations.of(kind)
        val items = open.groupBy {
            combinations.classOf(it)
        }.entries.sortedByDescending {
            it.value.size
        }.map { (id, ofClass) ->
            val declaring = byId.getValue(id)
            GapItem(declaring.file, declaring.firstLine, "`${declaring.name}`, ${ofClass.size} open", details = combinationLines(ofClass))
        }
        return GapGroup(title, meaning, items, open.size)
    }

    // each combination once, told from the shape that leaves the most of them behind
    private fun combinationLines(
        open: List<Combination>,
        mayLead: (LibraryElement) -> Boolean = { true },
    ): List<String> {
        val remaining = open.toMutableSet()
        return buildList {
            while (remaining.isNotEmpty()) {
                val leading = remaining.flatMap {
                    listOf(it.first, it.second)
                }.filter {
                    mayLead(byId.getValue(it))
                }.groupingBy {
                    it
                }.eachCount().maxBy {
                    it.value
                }.key
                val told = remaining.filter {
                    it.first == leading || it.second == leading
                }
                remaining -= told.toSet()
                val others = told.map {
                    byId.getValue(if (it.first == leading) it.second else it.first)
                }
                add("${shapesWords(listOf(byId.getValue(leading)))}, never with ${shapesWords(others)}")
            }
        }
    }

    // "one or several `states`, `Signal` or `Timer` as `trigger`, the `target` of several `Flow`, the holder `Part.parts`"
    private fun shapesWords(shapes: List<LibraryElement>): String {
        val (counted, classes) = shapes.partition {
            it.name in shapeNames
        }
        return (wordsByFamily(counted, ::countWords) + wordsByFamily(classes, ::classWords)).joinToString(", ")
    }

    private fun wordsByFamily(
        shapes: List<LibraryElement>,
        words: (ShapeFamily, List<LibraryElement>) -> String,
    ): List<String> {
        return shapes.groupBy {
            it.family
        }.map { (family, ofFamily) ->
            words(family, ofFamily)
        }
    }

    private fun ownerOf(family: ShapeFamily): LibraryElement {
        return byId.getValue(checkNotNull(family.owner))
    }

    private fun isOwnClass(shape: LibraryElement): Boolean {
        return shape.aspect == ShapeAspect.Content && ownerOf(shape.family).kind == ElementKind.Class
    }

    private fun countWords(
        family: ShapeFamily,
        shapes: List<LibraryElement>,
    ): String {
        val words = shapes.joinToString(" or ") {
            shapeNames.getValue(it.name)
        }
        val owner = ownerOf(family)
        return if (family.aspect == ShapeAspect.Referrers) {
            "the `${owner.name}` of $words `${enclosingName(owner)}`"
        } else {
            "$words `${owner.name}`"
        }
    }

    private fun classWords(
        family: ShapeFamily,
        shapes: List<LibraryElement>,
    ): String {
        val names = shapes.joinToString(" or ") {
            "`${it.name}`"
        }
        val owner = ownerOf(family)
        return when {
            family.aspect == ShapeAspect.Holder -> "the holder $names"
            owner.kind == ElementKind.Class -> "the class $names"
            else -> "$names as `${owner.name}`"
        }
    }

    private fun nextWords(statement: LibraryElement): List<String> {
        return openSteps.getValue(statement.id).map {
            "`${sourceOf(it)}` in `${enclosingName(it)}`"
        }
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
