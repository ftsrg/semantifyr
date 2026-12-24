/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage

class Uncovered<out T>(
    val subject: T,
    val state: CoverageState,
    val stateInSuites: List<CoverageState>,
)

class PairedContents(
    val first: LibraryElement,
    val second: LibraryElement,
)

class ClassCoverage(
    val declaration: LibraryElement,
    val instances: Count,
    val instancesInSuites: List<Count>,
    val operations: List<Uncovered<LibraryElement>>,
    val branches: List<Uncovered<LibraryElement>>,
    val featureContents: List<Uncovered<LibraryElement>>,
    val featurePairs: List<Uncovered<PairedContents>>,
    val improbablePairs: List<Uncovered<PairedContents>>,
    val mutants: List<Uncovered<Mutant>>?,
) {
    val columns = listOfNotNull(operations, branches, featureContents, featurePairs, mutants)
}

fun classCoveragesOf(merged: MergedCoverage): List<ClassCoverage> {
    return ClassCoverages(merged).classCoverages()
}

private class ClassCoverages(
    private val merged: MergedCoverage,
) {
    private val suites = merged.suites.map(merged::ofSuite)

    private val classes = merged.library.elements.filter {
        it.kind == ElementKind.Class
    }

    private val classesAndSubclasses = classes.associateWith { declaration ->
        classes.map {
            it.id
        }.filterTo(mutableSetOf()) {
            declaration.id in lineageOf(it)
        }
    }

    private val positions = merged.library.elements.withIndex().associate {
        it.value.id to it.index
    }

    private val classesOfFamilies = merged.library.elements.filter {
        it.kind == ElementKind.FeatureContent
    }.groupBy {
        it.family
    }.mapValues { (family, contents) ->
        if (family.relation == FeatureRelation.ReferredBy) {
            commonClassOrNull(merged.classesWith(contents.first().id))
        } else {
            enclosingClassOrNull(contents.first())
        }
    }

    private fun lineageOf(id: String): Set<String> {
        return setOf(id) + merged.elementOf(id).superclasses.flatMap(::lineageOf)
    }

    private fun commonClassOrNull(instantiated: Set<String>): LibraryElement? {
        if (instantiated.isEmpty()) {
            return null
        }
        return mostSpecialOf(
            classes.filter {
                classesAndSubclasses.getValue(it).containsAll(instantiated)
            },
        )
    }

    private fun mostSpecialOf(candidates: List<LibraryElement>): LibraryElement {
        return candidates.minBy {
            classesAndSubclasses.getValue(it).size
        }
    }

    private fun enclosingClassOrNull(element: LibraryElement): LibraryElement? {
        return merged.withOwners(element).last().takeIf {
            it.kind == ElementKind.Class
        }
    }

    fun classCoverages(): List<ClassCoverage> {
        val operations = uncoveredElements(ElementKind.Operation, MergedCoverage::coverageOf).groupBy {
            enclosingClassOrNull(it.subject)
        }
        val branches = uncoveredElements(ElementKind.Branch, MergedCoverage::coverageOfBranch).groupBy {
            enclosingClassOrNull(it.subject)
        }
        val featureContents = uncoveredElements(ElementKind.FeatureContent, MergedCoverage::coverageOf).groupBy {
            classesOfFamilies[it.subject.family]
        }
        val improbable = merged.uncoveredFeaturePairs.filter {
            it.kind == FeaturePairKind.Common
        }.map {
            FeaturePair(it.first, it.second)
        }.toSet()
        val featurePairs = uncoveredPairs(merged.featurePairs - improbable)
        val improbablePairs = uncoveredPairs(improbable)
        val mutants = merged.mutation?.let {
            unnoticedMutants(it).groupBy { mutant ->
                enclosingClassOrNull(merged.elementOf(mutant.subject.element))
            }
        }
        return classes.map { declaration ->
            ClassCoverage(
                declaration,
                instancesOf(declaration, merged),
                suites.map {
                    instancesOf(declaration, it)
                },
                operations[declaration].orEmpty(),
                branches[declaration].orEmpty(),
                featureContents[declaration].orEmpty(),
                featurePairs[declaration].orEmpty(),
                improbablePairs[declaration].orEmpty(),
                mutants?.let {
                    it[declaration].orEmpty()
                },
            )
        }
    }

    private fun instancesOf(declaration: LibraryElement, coverage: MergedCoverage): Count {
        val instantiated = classesAndSubclasses.getValue(declaration)
        val (compiled, uncompiled) = coverage.cases.partition {
            CoverageTime.CompileTime in it.coverage.covered
        }
        return Count(
            compiled.count {
                it.coverage.covered.getValue(CoverageTime.CompileTime).any(instantiated::contains)
            },
            uncompiled.count {
                it.coverage.covered[CoverageTime.Static].orEmpty().any(instantiated::contains)
            },
            coverage.cases.size,
        )
    }

    private fun uncoveredElements(
        kind: ElementKind,
        coverageIn: MergedCoverage.(LibraryElement) -> CoverageState,
    ): List<Uncovered<LibraryElement>> {
        return merged.library.elements.filter {
            it.kind == kind
        }.mapNotNull {
            uncoveredOrNull(it) { coverage ->
                coverage.coverageIn(it)
            }
        }
    }

    private fun unnoticedMutants(mutation: MergedMutation): List<Uncovered<Mutant>> {
        return mutation.mutants.mapNotNull { mutant ->
            uncoveredOrNull(mutant) {
                checkNotNull(it.mutation).stateOf(mutant).coverage
            }
        }
    }

    private fun <T> uncoveredOrNull(subject: T, stateIn: (MergedCoverage) -> CoverageState): Uncovered<T>? {
        val stateInSuites = suites.map(stateIn)
        if (stateInSuites.all { it == CoverageState.Covered }) {
            return null
        }
        return Uncovered(subject, stateIn(merged), stateInSuites)
    }

    private fun uncoveredPairs(pairs: Set<FeaturePair>): Map<LibraryElement, List<Uncovered<PairedContents>>> {
        return pairs.mapNotNull { pair ->
            uncoveredOrNull(pair) {
                it.stateOf(pair)
            }
        }.groupBy({
            classOfPair(it.subject)
        }, {
            Uncovered(paired(it.subject), it.state, it.stateInSuites)
        })
    }

    private fun contentsOf(pair: FeaturePair): List<LibraryElement> {
        return listOf(pair.first, pair.second).sortedBy(positions::getValue).map(merged::elementOf)
    }

    private fun classOfPair(pair: FeaturePair): LibraryElement {
        return mostSpecialOf(
            contentsOf(pair).mapNotNull {
                classesOfFamilies[it.family]
            },
        )
    }

    private fun paired(pair: FeaturePair): PairedContents {
        val declaration = classOfPair(pair)
        val (own, other) = contentsOf(pair).partition {
            classesOfFamilies[it.family] == declaration
        }
        val (first, second) = own + other
        return PairedContents(first, second)
    }
}
