/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.mutation

import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.compiler.pipeline.utils.OxstsFactory
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.coverage.recording.Rounds
import hu.bme.mit.semantifyr.coverage.recording.createAssignment
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AG
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ChoiceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.HavocOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInteger
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration
import org.eclipse.xtext.EcoreUtil2

class MutantRounds(
    inlinedOxsts: InlinedOxsts,
    private val selector: VariableDeclaration,
    selectorValues: Map<String, Int>,
    libraryVerdict: VerificationVerdict,
) : Rounds {
    private val verdictWithTrace = if (inlinedOxsts.property.expression is AG) {
        VerificationVerdict.Failed
    } else {
        VerificationVerdict.Passed
    }

    private val libraryHasTrace = libraryVerdict == verdictWithTrace

    private val occurring = inlinedOxsts.eAllOfType<ComparisonOperator>().filter {
        refersToSelector(it.left)
    }.map {
        (it.right as LiteralInteger).value
    }.toSet()

    private val open = selectorValues.filterValues {
        it in occurring
    }.toMutableMap()

    // every pass keeps the verdict of every mutant, so one that no longer occurs has the library's
    private val answers = (selectorValues.keys - open.keys).associateWithTo(mutableMapOf()) {
        false
    }

    private val starts = inlinedOxsts.initTransition.branches.map { branch ->
        val havocs = branch.eAllOfType<HavocOperation>().filter {
            refersToSelector(it.reference)
        }.toList()
        havocs.forEach(EcoreUtil2::remove)
        OxstsFactory.createChoiceOperation().also {
            branch.steps.add(0, it)
        }
    }

    val noticed: Set<String>
        get() {
            return answers.filterValues { it }.keys
        }

    val unnoticed: Set<String>
        get() {
            return answers.filterValues { !it }.keys
        }

    override val isFinished: Boolean
        get() {
            return open.isEmpty()
        }

    override fun prepare(inlinedOxsts: InlinedOxsts) {
        starts.forEach(::chooseAnOpenMutant)
    }

    private fun chooseAnOpenMutant(start: ChoiceOperation) {
        start.branches.clear()
        for (value in open.values) {
            start.branches += OxstsFactory.createSequenceOperation().also {
                it.steps += createAssignment(selector, OxstsFactory.createLiteralInteger(value))
            }
        }
    }

    override fun settle(result: BackendVerificationResult): Boolean {
        if (!result.isTrusted || !result.verdict.isDecisive) {
            return false
        }
        if (result.verdict != verdictWithTrace) {
            answer(open.keys.toSet(), hasTrace = false)
            return true
        }
        val chosen = result.inlinedWitness?.initializedState?.values?.firstOrNull {
            it.variable === selector
        }?.value as? LiteralInteger
        val mutant = open.entries.firstOrNull {
            it.value == chosen?.value
        } ?: return false
        answer(setOf(mutant.key), hasTrace = true)
        return true
    }

    private fun answer(mutants: Set<String>, hasTrace: Boolean) {
        open -= mutants
        mutants.associateWithTo(answers) {
            hasTrace != libraryHasTrace
        }
    }

    private fun refersToSelector(expression: Any): Boolean {
        return expression is ElementReference && expression.element === selector
    }
}
