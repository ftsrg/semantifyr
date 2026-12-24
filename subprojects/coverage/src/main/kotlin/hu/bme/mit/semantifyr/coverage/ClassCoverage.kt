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
    val kind: FeaturePairKind?,
)

class ClassCoverage(
    val declaration: LibraryElement,
    val instances: Count,
    val instancesInSuites: List<Count>,
    val operations: List<Uncovered<LibraryElement>>,
    val featureContents: List<Uncovered<LibraryElement>>,
    val featurePairs: List<Uncovered<PairedContents>>,
    val improbablePairs: List<Uncovered<PairedContents>>,
) {
    val columns = listOf(operations, featureContents, featurePairs)
}

fun classCoveragesOf(merged: MergedCoverage, sources: Map<String, List<String>>): List<ClassCoverage> {
    return ClassCoverages(merged, ClassHierarchy(merged.library, sources)).classCoverages()
}

private class ClassCoverages(
    private val merged: MergedCoverage,
    private val hierarchy: ClassHierarchy,
) {
    private val suites = merged.suites.map(merged::ofSuite)

    private val classes = merged.library.elements.filter {
        it.kind == ElementKind.Class
    }

    private val positions = merged.library.elements.withIndex().associate {
        it.value to it.index
    }

    private val classesOfFamilies = merged.library.elements.filter {
        it.kind == ElementKind.FeatureContent
    }.groupBy {
        it.family
    }.mapValues { (family, contents) ->
        classOfFamilyOrNull(family, contents.first())
    }

    private fun classOfFamilyOrNull(family: FeatureContentFamily, content: LibraryElement): LibraryElement? {
        if (family.relation != FeatureRelation.ReferredBy) {
            return enclosingClassOrNull(content)
        }
        val classesWithIt = merged.classesWith(content.id)
        return hierarchy.commonClassOrNull(classesWithIt) ?: classesWithIt.firstOrNull()?.let(merged::elementOf)
    }

    private fun enclosingClassOrNull(element: LibraryElement): LibraryElement? {
        return merged.withOwners(element).last().takeIf {
            it.kind == ElementKind.Class
        }
    }

    fun classCoverages(): List<ClassCoverage> {
        val operations = uncoveredElements(ElementKind.Operation).groupBy {
            enclosingClassOrNull(it.subject)
        }
        val featureContents = uncoveredElements(ElementKind.FeatureContent).groupBy {
            classesOfFamilies[it.subject.family]
        }
        val featurePairs = uncoveredPairs()
        return classes.map { declaration ->
            val (improbable, probable) = featurePairs[declaration].orEmpty().partition {
                it.subject.kind == FeaturePairKind.Common
            }
            ClassCoverage(
                declaration,
                instancesOf(declaration, merged),
                suites.map {
                    instancesOf(declaration, it)
                },
                operations[declaration].orEmpty(),
                featureContents[declaration].orEmpty(),
                probable,
                improbable,
            )
        }
    }

    private fun instancesOf(declaration: LibraryElement, coverage: MergedCoverage): Count {
        // an abstract class is instantiated by a model's own subclass, or where a containment is not redefined
        val instantiated = hierarchy.concreteSubclassesOf(declaration) + declaration.id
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

    private fun uncoveredElements(kind: ElementKind): List<Uncovered<LibraryElement>> {
        return merged.library.elements.filter {
            it.kind == kind
        }.mapNotNull {
            uncoveredOrNull(it) { coverage ->
                coverage.stateOf(it)?.coverage ?: CoverageState.Covered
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

    private fun uncoveredPairs(): Map<LibraryElement, List<Uncovered<PairedContents>>> {
        val kinds = merged.uncoveredFeaturePairs.associate {
            FeaturePair(it.first, it.second) to it.kind
        }
        return merged.featurePairs.mapNotNull { pair ->
            uncoveredOrNull(pair) {
                it.stateOf(pair)
            }
        }.groupBy({
            classOfPair(it.subject)
        }, {
            Uncovered(paired(it.subject, kinds[it.subject]), it.state, it.stateInSuites)
        })
    }

    private fun contentsOf(pair: FeaturePair): List<LibraryElement> {
        return listOf(pair.first, pair.second).map(merged::elementOf).sortedBy(positions::getValue)
    }

    private fun classOfPair(pair: FeaturePair): LibraryElement {
        return contentsOf(pair).mapNotNull {
            classesOfFamilies[it.family]
        }.maxWith(hierarchy.generalFirst)
    }

    private fun paired(pair: FeaturePair, kind: FeaturePairKind?): PairedContents {
        val declaration = classOfPair(pair)
        val (own, other) = contentsOf(pair).partition {
            classesOfFamilies[it.family] == declaration
        }
        val (first, second) = own + other
        return PairedContents(first, second, kind)
    }
}
