/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.report

import hu.bme.mit.semantifyr.coverage.CoverageTime
import hu.bme.mit.semantifyr.coverage.ElementKind
import hu.bme.mit.semantifyr.coverage.ElementState
import hu.bme.mit.semantifyr.coverage.FeatureContent
import hu.bme.mit.semantifyr.coverage.FeaturePairKind
import hu.bme.mit.semantifyr.coverage.FeatureRelation
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.RecordedCase
import hu.bme.mit.semantifyr.coverage.Step
import hu.bme.mit.semantifyr.coverage.UncoveredFeaturePair
import hu.bme.mit.semantifyr.coverage.stateOf

private val contentWords = mapOf(
    FeatureContent.NOTHING to "no",
    FeatureContent.NONE to "no",
    FeatureContent.NOT_REDEFINED to "a not redefined",
    FeatureContent.REDEFINED to "a redefined",
    FeatureContent.INSTANCE to "a",
    FeatureContent.ONE to "one",
    FeatureContent.SEVERAL to "several",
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
    Branch("Branches never taken", "The operation is reached, and it never goes this way."),
    FeatureContent("Feature contents never seen", "No test has an instance like this. Its feature pairs are not counted before one does."),
    FeaturePair("Feature pairs never seen", "Each of the two occurs in some test, and no instance has both."),
    EmptyFeaturePair("Feature pairs with nothing", "No instance has both, and one of the two is a feature left empty or not redefined, or a reference that nothing makes."),
    CommonFeaturePair("Feature pairs that may be impossible", "Both occur in most cases, and still never in one instance."),
    Step("Steps never taken", "One operation never runs in the step before the other."),
}

class GapItem(
    val at: LibraryElement,
    val elements: List<LibraryElement>,
    val note: LineNote,
    val source: String? = at.name.takeIf {
        at.kind == ElementKind.Operation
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
        it.kind != ElementKind.FeatureContent && it.kind != ElementKind.Branch
    }

    private val openBranches = elements.filter {
        it.kind == ElementKind.Branch && isOutermostGap(it)
    }

    private val openContents = elements.filter {
        it.kind == ElementKind.FeatureContent && !isOwnClass(it) && isOutermostGap(it)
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
        GapGroup(GapKind.Undecided, constructGaps(ElementState.Undecided) + partGaps(openBranches + openContents, true) + stepGaps(merged.undecidedSteps)),
        partGroup(GapKind.Branch, openBranches),
        partGroup(GapKind.FeatureContent, openContents),
        featurePairGroup(GapKind.FeaturePair, FeaturePairKind.Present),
        featurePairGroup(GapKind.EmptyFeaturePair, FeaturePairKind.Empty),
        featurePairGroup(GapKind.CommonFeaturePair, FeaturePairKind.Common),
        GapGroup(GapKind.Step, stepGaps(merged.uncoveredSteps), merged.uncoveredSteps.size),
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
        val operations = constructs.count {
            it.kind == ElementKind.Operation && it != element && states[it.id] == states[element.id] && element in merged.withOwners(it)
        }
        if (operations == 0) {
            return ""
        }
        return ", with ${counted(operations, "operation")}"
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
            if (owner.kind == ElementKind.Operation) {
                GapItem(owner, it, LineNote("${namesOf(it)}, in `${qualifiedName(owner)}`"))
            } else {
                GapItem(owner, it, LineNote(contentsWords(it) + placeWords(it.first().relation, owner)))
            }
        }
    }

    private fun placeWords(relation: FeatureRelation, owner: LibraryElement): String {
        return when (relation) {
            FeatureRelation.Holds -> ", in `${enclosingName(owner)}`"
            FeatureRelation.ReferredBy -> ""
            FeatureRelation.HeldBy -> ", for a `${owner.name}`"
        }
    }

    private fun stepGaps(steps: Set<Step>): List<GapItem> {
        return steps.groupBy {
            merged.elementOf(it.operation)
        }.map { (operation, ofOperation) ->
            val next = ofOperation.map {
                merged.elementOf(it.next)
            }
            GapItem(operation, next, LineNote("${operationWords(operation)}, before ${next.joinToString(transform = ::operationWords)}"))
        }
    }

    private fun operationWords(operation: LibraryElement): String {
        return "`${operation.name}` in `${enclosingName(operation)}`"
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
            val contents = openContents.filter {
                it.owner == element.id
            }.groupBy {
                missingWords(it, "never seen")
            }
            for ((words, missing) in contents) {
                add(LineNote("$words: ${contentsWords(missing)}"))
            }
            val open = merged.uncoveredFeaturePairs.filter {
                it.kind == FeaturePairKind.Present && contentsOf(it).any { content ->
                    content.owner == element.id
                }
            }
            if (open.isNotEmpty()) {
                val details = featurePairLines(open) {
                    it.owner == element.id
                }
                add(LineNote("${counted(open.size, "feature pair")} never seen", details))
            }
            val next = merged.uncoveredSteps.filter {
                it.operation == element.id
            }
            if (next.isNotEmpty()) {
                val details = next.map {
                    operationWords(merged.elementOf(it.next))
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

    private fun featurePairGroup(kind: GapKind, featurePairKind: FeaturePairKind): GapGroup {
        val open = merged.uncoveredFeaturePairs.filter {
            it.kind == featurePairKind
        }
        val items = open.groupBy(::instanceClassOf).entries.sortedByDescending {
            it.value.size
        }.map { (declaring, ofClass) ->
            GapItem(declaring, ofClass.flatMap(::contentsOf).distinct(), LineNote("`${declaring.name}`, ${ofClass.size} open", featurePairLines(ofClass)))
        }
        return GapGroup(kind, items, open.size)
    }

    private fun contentsOf(featurePair: UncoveredFeaturePair): List<LibraryElement> {
        return listOf(merged.elementOf(featurePair.first), merged.elementOf(featurePair.second))
    }

    private fun instanceClassOf(featurePair: UncoveredFeaturePair): LibraryElement {
        val special = contentsOf(featurePair).filter {
            it.relation != FeatureRelation.ReferredBy
        }.minByOrNull { content ->
            elements.count {
                content.id in it.featureContents
            }
        }
        if (special != null) {
            return merged.withOwners(special).first {
                it.kind == ElementKind.Class
            }
        }
        val instance = elements.first {
            featurePair.first in it.featureContents && featurePair.second in it.featureContents
        }
        return instance.featureContents.map {
            ownerOf(merged.elementOf(it))
        }.firstOrNull {
            it.kind == ElementKind.Class
        } ?: instance
    }

    private fun featurePairLines(
        open: List<UncoveredFeaturePair>,
        mayLead: (LibraryElement) -> Boolean = {
            true
        },
    ): List<String> {
        val remaining = open.map(::contentsOf).toMutableList()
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
                add("${contentsWords(listOf(leading))}, never with ${contentsWords(others)}")
            }
        }
    }

    private fun contentsWords(contents: List<LibraryElement>): String {
        return contents.groupBy {
            it.family
        }.values.joinToString {
            familyWords(it)
        }
    }

    private fun familyWords(contents: List<LibraryElement>): String {
        val owner = ownerOf(contents.first())
        val (counts, classes) = contents.partition {
            it.name in contentWords
        }
        val count = counts.joinToString(" or ") {
            contentWords.getValue(it.name)
        }
        return when (contents.first().relation) {
            FeatureRelation.HeldBy -> "the holder ${namesOf(contents)}"
            FeatureRelation.ReferredBy -> "the `${owner.name}` of $count `${enclosingName(owner)}`"
            FeatureRelation.Holds -> when {
                owner.kind == ElementKind.Class -> "the class ${namesOf(contents)}"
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

    private fun isOwnClass(content: LibraryElement): Boolean {
        return content.relation == FeatureRelation.Holds && ownerOf(content).kind == ElementKind.Class
    }

    private fun namedChain(element: LibraryElement): List<String> {
        return merged.withOwners(element).filter {
            it.kind != ElementKind.Operation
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
