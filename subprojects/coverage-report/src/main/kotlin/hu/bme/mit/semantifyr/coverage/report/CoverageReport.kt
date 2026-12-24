/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.report

import hu.bme.mit.semantifyr.coverage.CombinationKind
import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.ElementState
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.OpenCombination
import hu.bme.mit.semantifyr.coverage.RecordedCase
import hu.bme.mit.semantifyr.coverage.ShapeAspect
import hu.bme.mit.semantifyr.coverage.ShapeName
import hu.bme.mit.semantifyr.coverage.Step
import hu.bme.mit.semantifyr.coverage.stateOf

private val shapeWords = mapOf(
    ShapeName.ABSENT to "no",
    ShapeName.NONE to "no",
    ShapeName.DEFAULT to "the default",
    ShapeName.WRITTEN to "a written",
    ShapeName.ONE to "one",
    ShapeName.SEVERAL to "several",
)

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

enum class GapKind(
    val title: String,
    val meaning: String,
) {
    Dead("Dead code", "No call reaches it from anything a test uses."),
    UnusedClass("Classes no test uses", "Neither a test nor anything it uses refers to them."),
    NotCompiled("Never compiled", "Calls lead to it, and no test has the construct that needs it."),
    NotRun("Never run", "It is compiled into some test, and no reachable state performs it."),
    Undecided("Undecided", "The recording leaves open whether a test gets here."),
    Branch("Branches never taken", "The statement is reached, and it never goes this way."),
    Shape("Shapes never seen", "No test has an instance like this. Its combinations are not counted before one does."),
    Combination("Combinations never seen", "Each of the two occurs in some test, and no instance has both."),
    EmptyCombination("Combinations with nothing", "No instance has both, and one of the two is a feature left empty or at its default, or a reference that nothing makes."),
    CommonCombination("Combinations that may be impossible", "Both occur in most cases, and still never in one instance."),
    Step("Steps never taken", "One statement never runs in the step before the other."),
}

class GapItem(
    val at: LibraryElement,
    val elements: List<LibraryElement>,
    val note: LineNote,
    val source: String? = at.name.takeIf {
        at.kind == ElementKind.Statement
    },
)

class GapGroup(
    val kind: GapKind,
    val items: List<GapItem>,
    val count: Int = items.size,
)

class CoverageReport(
    val merged: MergedCoverage,
    sources: Map<String, List<String>>,
) {
    private val elements = merged.library.elements

    private val states = elements.mapNotNull { element ->
        merged.stateOf(element)?.let {
            element.id to it
        }
    }.toMap()

    private val constructs = elements.filter {
        it.kind != ElementKind.Shape && it.kind != ElementKind.Branch
    }

    private val openBranches = elements.filter {
        it.kind == ElementKind.Branch && isOutermostGap(it)
    }

    private val openShapes = elements.filter {
        it.kind == ElementKind.Shape && !isOwnClass(it) && isOutermostGap(it)
    }

    val files = merged.library.files.map {
        sourceFileOf(it.path, sources.getValue(it.path))
    }

    val gaps = listOf(
        GapGroup(
            GapKind.Dead,
            constructGaps(ElementState.NotReachable) {
                it.kind != ElementKind.Class
            },
        ),
        GapGroup(
            GapKind.UnusedClass,
            constructGaps(ElementState.NotReachable) {
                it.kind == ElementKind.Class
            },
        ),
        GapGroup(GapKind.NotCompiled, constructGaps(ElementState.NotCompiled)),
        GapGroup(GapKind.NotRun, constructGaps(ElementState.NotRun)),
        GapGroup(GapKind.Undecided, constructGaps(ElementState.Undecided) + partGaps(openBranches + openShapes, true) + stepGaps(merged.undecidedSteps)),
        partGroup(GapKind.Branch, openBranches),
        partGroup(GapKind.Shape, openShapes),
        combinationGroup(GapKind.Combination, CombinationKind.Present),
        combinationGroup(GapKind.EmptyCombination, CombinationKind.Empty),
        combinationGroup(GapKind.CommonCombination, CombinationKind.Common),
        GapGroup(GapKind.Step, stepGaps(merged.openSteps), merged.openSteps.size),
    ).filter {
        it.items.isNotEmpty()
    }

    private fun isOutermostGap(element: LibraryElement): Boolean {
        return states[element.id]?.isGap == true && states[element.owner]?.isGap != true
    }

    private fun constructGaps(
        state: ElementState,
        accepts: (LibraryElement) -> Boolean = {
            true
        },
    ): List<GapItem> {
        return constructs.filter {
            states[it.id] == state && states[it.owner] != state && accepts(it)
        }.map {
            GapItem(it, listOf(it), LineNote("`${qualifiedName(it)}`${sizeWords(it)}"))
        }
    }

    private fun sizeWords(element: LibraryElement): String {
        val statements = constructs.count {
            it.kind == ElementKind.Statement && it != element && states[it.id] == states[element.id] && element in merged.withOwners(it)
        }
        if (statements == 0) {
            return ""
        }
        return ", with ${counted(statements, "statement")}"
    }

    private fun partGroup(kind: GapKind, parts: List<LibraryElement>): GapGroup {
        val items = partGaps(parts, false)
        return GapGroup(
            kind,
            items,
            items.sumOf {
                it.elements.size
            },
        )
    }

    private fun partGaps(parts: List<LibraryElement>, isUndecided: Boolean): List<GapItem> {
        return parts.filter {
            (states[it.id] == ElementState.Undecided) == isUndecided
        }.groupBy {
            it.family
        }.values.map {
            val owner = ownerOf(it.first())
            if (owner.kind == ElementKind.Statement) {
                GapItem(owner, it, LineNote("${namesOf(it)}, in `${qualifiedName(owner)}`"))
            } else {
                GapItem(owner, it, LineNote(shapesWords(it) + placeWords(it.first().aspect, owner)))
            }
        }
    }

    private fun placeWords(aspect: ShapeAspect, owner: LibraryElement): String {
        return when (aspect) {
            ShapeAspect.Content -> ", in `${enclosingName(owner)}`"
            ShapeAspect.Referrers -> ""
            ShapeAspect.Holder -> ", for a `${owner.name}`"
        }
    }

    private fun stepGaps(steps: Set<Step>): List<GapItem> {
        return steps.groupBy {
            merged.elementOf(it.statement)
        }.map { (statement, ofStatement) ->
            val next = ofStatement.map {
                merged.elementOf(it.next)
            }
            GapItem(statement, next, LineNote("${statementWords(statement)}, before ${next.joinToString(transform = ::statementWords)}"))
        }
    }

    private fun statementWords(statement: LibraryElement): String {
        return "`${statement.name}` in `${enclosingName(statement)}`"
    }

    private fun sourceFileOf(path: String, lines: List<String>): SourceFile {
        val inFile = elements.filter {
            it.file == path
        }
        val declared = inFile.filter {
            it in constructs
        }
        val starting = inFile.groupBy {
            it.firstLine
        }
        return SourceFile(
            path,
            lines.mapIndexed { index, text ->
                val number = index + 1
                val decisive = decisiveElement(declared, number, text)
                SourceLine(
                    number,
                    text,
                    states[decisive?.id],
                    decisive?.let(::reachingCases),
                    starting[number].orEmpty().flatMap(::notesOf),
                )
            },
        )
    }

    private fun decisiveElement(
        declared: List<LibraryElement>,
        line: Int,
        text: String,
    ): LibraryElement? {
        if (text.trim().startsWith("//") || text.none(Char::isLetterOrDigit)) {
            return null
        }
        val starting = declared.filter {
            it.firstLine == line
        }
        val candidates = starting.ifEmpty {
            declared.filter {
                line in it.firstLine..it.lastLine
            }.sortedBy {
                it.lastLine - it.firstLine
            }.take(1).filter {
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

    private fun notesOf(element: LibraryElement): List<LineNote> {
        return buildList {
            if (element.notMeasured != null) {
                add(LineNote("not measured: ${element.notMeasured}"))
            }
            if (element in openBranches) {
                add(LineNote("`${element.name}` ${missingWords(element, "never taken")}"))
            }
            val shapes = openShapes.filter {
                it.owner == element.id
            }.groupBy {
                missingWords(it, "never seen")
            }
            for ((words, missing) in shapes) {
                add(LineNote("$words: ${shapesWords(missing)}"))
            }
            val open = merged.openCombinations.filter {
                it.kind == CombinationKind.Present && shapesOf(it).any { shape ->
                    shape.owner == element.id
                }
            }
            if (open.isNotEmpty()) {
                val details = combinationLines(open) {
                    it.owner == element.id
                }
                add(LineNote("${counted(open.size, "combination")} never seen", details))
            }
            val next = merged.openSteps.filter {
                it.statement == element.id
            }
            if (next.isNotEmpty()) {
                val details = next.map {
                    statementWords(merged.elementOf(it.next))
                }
                add(LineNote("${counted(next.size, "next step")} never taken", details))
            }
        }
    }

    private fun missingWords(element: LibraryElement, words: String): String {
        return if (states[element.id] == ElementState.Undecided) {
            "undecided"
        } else {
            words
        }
    }

    private fun combinationGroup(kind: GapKind, combinationKind: CombinationKind): GapGroup {
        val open = merged.openCombinations.filter {
            it.kind == combinationKind
        }
        val items = open.groupBy(::instanceClassOf).entries.sortedByDescending {
            it.value.size
        }.map { (declaring, ofClass) ->
            GapItem(declaring, ofClass.flatMap(::shapesOf).distinct(), LineNote("`${declaring.name}`, ${ofClass.size} open", combinationLines(ofClass)))
        }
        return GapGroup(kind, items, open.size)
    }

    private fun shapesOf(combination: OpenCombination): List<LibraryElement> {
        return listOf(merged.elementOf(combination.first), merged.elementOf(combination.second))
    }

    private fun instanceClassOf(combination: OpenCombination): LibraryElement {
        val special = shapesOf(combination).filter {
            it.aspect != ShapeAspect.Referrers
        }.minByOrNull { shape ->
            elements.count {
                shape.id in it.shapes
            }
        }
        if (special != null) {
            return merged.withOwners(special).first {
                it.kind == ElementKind.Class
            }
        }
        val instance = elements.first {
            combination.first in it.shapes && combination.second in it.shapes
        }
        return instance.shapes.map {
            ownerOf(merged.elementOf(it))
        }.firstOrNull {
            it.kind == ElementKind.Class
        } ?: instance
    }

    private fun combinationLines(
        open: List<OpenCombination>,
        mayLead: (LibraryElement) -> Boolean = {
            true
        },
    ): List<String> {
        val remaining = open.map(::shapesOf).toMutableList()
        return buildList {
            while (remaining.isNotEmpty()) {
                val leading = remaining.flatten().filter(mayLead).groupingBy {
                    it
                }.eachCount().maxBy {
                    it.value
                }.key
                val told = remaining.filter {
                    leading in it
                }
                remaining -= told.toSet()
                val others = told.flatten().filter {
                    it != leading
                }
                add("${shapesWords(listOf(leading))}, never with ${shapesWords(others)}")
            }
        }
    }

    private fun shapesWords(shapes: List<LibraryElement>): String {
        return shapes.groupBy {
            it.family
        }.values.joinToString {
            familyWords(it)
        }
    }

    private fun familyWords(shapes: List<LibraryElement>): String {
        val owner = ownerOf(shapes.first())
        val (counts, classes) = shapes.partition {
            it.name in shapeWords
        }
        val count = counts.joinToString(" or ") {
            shapeWords.getValue(it.name)
        }
        return when (shapes.first().aspect) {
            ShapeAspect.Holder -> "the holder ${namesOf(shapes)}"
            ShapeAspect.Referrers -> "the `${owner.name}` of $count `${enclosingName(owner)}`"
            ShapeAspect.Content -> when {
                owner.kind == ElementKind.Class -> "the class ${namesOf(shapes)}"
                classes.isEmpty() -> "$count `${owner.name}`"
                counts.isEmpty() -> "${namesOf(classes)} as `${owner.name}`"
                else -> "$count `${owner.name}`, ${namesOf(classes)} as `${owner.name}`"
            }
        }
    }

    private fun namesOf(elements: List<LibraryElement>): String {
        return elements.joinToString(" or ") {
            "`${it.name}`"
        }
    }

    private fun ownerOf(element: LibraryElement): LibraryElement {
        return merged.elementOf(checkNotNull(element.owner))
    }

    private fun isOwnClass(shape: LibraryElement): Boolean {
        return shape.aspect == ShapeAspect.Content && ownerOf(shape).kind == ElementKind.Class
    }

    private fun namedChain(element: LibraryElement): List<String> {
        return merged.withOwners(element).filter {
            it.kind != ElementKind.Statement
        }.map {
            it.name
        }.toList().reversed()
    }

    private fun qualifiedName(element: LibraryElement): String {
        return namedChain(element).joinToString(".")
    }

    private fun enclosingName(element: LibraryElement): String {
        return namedChain(element).first()
    }
}

fun counted(count: Int, noun: String): String {
    return if (count == 1) {
        "1 $noun"
    } else {
        "$count ${noun}s"
    }
}
