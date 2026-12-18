/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.nuxmv.transformation

import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration

class NuxmvEmissionContext(
    private val transitionKind: NuxmvTransitionKind,
    private val branchTag: String,
    seed: NuxmvBranch,
) {

    val inputVariables = mutableListOf<NuxmvIVariable>()
    val frozenVariables = mutableListOf<NuxmvFrozenVariable>()

    private val primeCounter = seed.newPrimes.groupingBy {
        it.variable
    }.eachCount().toMutableMap()
    private var nextChoiceId = 0

    fun freshPrime(variable: VariableDeclaration, variableName: String): NuxmvPrimedDeclaration {
        val primeIndex = (primeCounter[variable] ?: 0) + 1
        primeCounter[variable] = primeIndex
        return NuxmvPrimedDeclaration("${variableName}__${transitionKind.tagName}_${branchTag}_$primeIndex", variable)
    }

    fun freshChoiceVariable(branchCount: Int): String {
        require(branchCount >= 2) {
            "choice variable branch count must be >= 2 (got $branchCount)"
        }
        val name = "nondet_${transitionKind.tagName}_${branchTag}_$nextChoiceId"
        nextChoiceId++
        val domain = "0..${branchCount - 1}"
        when (transitionKind) {
            NuxmvTransitionKind.Init -> frozenVariables += NuxmvFrozenVariable(name, domain)
            NuxmvTransitionKind.Tran -> inputVariables += NuxmvIVariable(name, domain)
        }
        return name
    }
}
