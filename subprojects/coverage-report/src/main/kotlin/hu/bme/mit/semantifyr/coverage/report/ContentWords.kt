/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.coverage.report

import hu.bme.mit.semantifyr.coverage.FeatureContent
import hu.bme.mit.semantifyr.coverage.FeatureRelation
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.MergedCoverage
import hu.bme.mit.semantifyr.coverage.PairedContents

class ContentWords(
    private val merged: MergedCoverage,
) {
    private val heldAmounts = mapOf(
        FeatureContent.NOTHING to "nothing",
        FeatureContent.INSTANCE to "an instance",
        FeatureContent.NONE to "nothing",
        FeatureContent.ONE to "one instance",
        FeatureContent.SEVERAL to "several instances",
    )

    private val redefinitions = mapOf(
        FeatureContent.NOT_REDEFINED to "is not redefined",
        FeatureContent.REDEFINED to "is redefined",
    )

    // backticks enclose code
    fun wordsOf(contents: List<LibraryElement>): String {
        val owner = merged.elementOf(checkNotNull(contents.first().owner))
        val names = contents.map {
            it.name
        }
        return when (contents.first().relation) {
            FeatureRelation.HeldBy -> "${joined(names.map { "`$it`" }, "or")} holds it"
            FeatureRelation.ReferredBy -> referringWords(names, owner)
            FeatureRelation.Holds -> if (owner.owner == null) {
                "it is ${joined(names.map(::classWords), "or")}"
            } else {
                "`${owner.name}` ${holdingWords(names)}"
            }
        }
    }

    private fun referringWords(names: List<String>, feature: LibraryElement): String {
        val amounts = names.map {
            if (it == FeatureContent.NONE) {
                "no"
            } else {
                it
            }
        }
        val holder = merged.withOwners(feature).last().name
        val verb = if (names.last() == FeatureContent.SEVERAL) {
            "instances refer"
        } else {
            "refers"
        }
        return "${joined(amounts, "or")} `$holder` $verb to it as `${feature.name}`"
    }

    private fun holdingWords(names: List<String>): String {
        val (redefined, held) = names.partition {
            it in redefinitions
        }
        val holdings = held.map {
            heldAmounts[it] ?: classWords(it)
        }
        val parts = redefined.map(redefinitions::getValue) + listOfNotNull(
            joined(holdings, "or").takeIf {
                it.isNotEmpty()
            }?.let {
                "holds $it"
            },
        )
        return joined(parts, "or")
    }

    private fun classWords(name: String): String {
        val article = if (name.first() in "AEIOU") {
            "an"
        } else {
            "a"
        }
        return "$article `$name`"
    }
}

class PairGroup(
    val first: List<LibraryElement>,
    val second: List<LibraryElement>,
)

fun groupsOf(pairs: List<PairedContents>): List<PairGroup> {
    return pairs.groupBy {
        it.first.family to it.second.family
    }.values.flatMap { ofFamilies ->
        val byFirst = alikeOf(ofFamilies, PairedContents::first, PairedContents::second)
        val bySecond = alikeOf(ofFamilies, PairedContents::second, PairedContents::first)
        if (byFirst.size <= bySecond.size) {
            byFirst.map { (partners, contents) ->
                PairGroup(contents, partners)
            }
        } else {
            bySecond.map { (partners, contents) ->
                PairGroup(partners, contents)
            }
        }
    }
}

private fun alikeOf(
    pairs: List<PairedContents>,
    content: (PairedContents) -> LibraryElement,
    partner: (PairedContents) -> LibraryElement,
): Map<List<LibraryElement>, List<LibraryElement>> {
    return pairs.groupBy(content, partner).entries.groupBy({
        it.value
    }, {
        it.key
    })
}

fun joined(parts: List<String>, conjunction: String): String {
    return when (parts.size) {
        0, 1 -> parts.joinToString()
        2 -> parts.joinToString(" $conjunction ")
        else -> "${parts.dropLast(1).joinToString()}, $conjunction ${parts.last()}"
    }
}
