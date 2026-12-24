/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import tools.refinery.logic.term.Term
import java.math.BigInteger

@Suppress("UNCHECKED_CAST")
class CompiledTerm(
    private val term: Term<*>,
    val kind: PatternType.Kind,
) {

    fun untypedTerm(): Term<Any> {
        return term as Term<Any>
    }

    fun integerTerm(): Term<BigInteger> {
        check(kind == PatternType.Kind.INT) {
            "A $kind term is no integer"
        }
        return term as Term<BigInteger>
    }

    fun toRealTerm(): Term<Double> {
        if (kind == PatternType.Kind.INT) {
            return IntegerToRealTerm(integerTerm())
        }
        check(kind == PatternType.Kind.REAL) {
            "A $kind term is no real"
        }
        return term as Term<Double>
    }

}
