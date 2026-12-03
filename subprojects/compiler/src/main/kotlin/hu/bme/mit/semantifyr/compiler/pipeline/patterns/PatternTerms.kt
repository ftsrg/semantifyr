/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticOp
import tools.refinery.logic.term.BinaryTerm
import tools.refinery.logic.term.StatefulAggregate
import tools.refinery.logic.term.StatefulAggregator
import tools.refinery.logic.term.StatelessAggregator
import tools.refinery.logic.term.Term
import tools.refinery.logic.term.UnaryTerm
import java.math.BigInteger

// a pattern's integers are mathematical: Refinery's own integer terms wrap at 32 bits

class IntegerArithmeticTerm(
    private val operator: ArithmeticOp,
    left: Term<BigInteger>,
    right: Term<BigInteger>,
) : BinaryTerm<BigInteger, BigInteger, BigInteger>(BigInteger::class.java, BigInteger::class.java, BigInteger::class.java, left, right) {

    // a division by zero has no value, so the literal reading it does not match, as Refinery's own terms do
    override fun doEvaluate(
        left: BigInteger,
        right: BigInteger,
    ): BigInteger? {
        return when (operator) {
            ArithmeticOp.ADD -> left + right
            ArithmeticOp.SUB -> left - right
            ArithmeticOp.MUL -> left * right
            ArithmeticOp.DIV -> {
                if (right.signum() == 0) {
                    null
                } else {
                    left / right
                }
            }
        }
    }

    override fun constructWithSubTerms(
        newLeft: Term<BigInteger>,
        newRight: Term<BigInteger>,
    ): Term<BigInteger> {
        return IntegerArithmeticTerm(operator, newLeft, newRight)
    }

    override fun toString(): String {
        return "($left $operator $right)"
    }

}

class RealArithmeticTerm(
    private val operator: ArithmeticOp,
    left: Term<Double>,
    right: Term<Double>,
) : BinaryTerm<Double, Double, Double>(Double::class.javaObjectType, Double::class.javaObjectType, Double::class.javaObjectType, left, right) {

    override fun doEvaluate(
        left: Double,
        right: Double,
    ): Double? {
        return when (operator) {
            ArithmeticOp.ADD -> left + right
            ArithmeticOp.SUB -> left - right
            ArithmeticOp.MUL -> left * right
            ArithmeticOp.DIV -> {
                if (right == 0.0) {
                    null
                } else {
                    left / right
                }
            }
        }
    }

    override fun constructWithSubTerms(
        newLeft: Term<Double>,
        newRight: Term<Double>,
    ): Term<Double> {
        return RealArithmeticTerm(operator, newLeft, newRight)
    }

    override fun toString(): String {
        return "($left $operator $right)"
    }

}

class IntegerNegationTerm(
    body: Term<BigInteger>,
) : UnaryTerm<BigInteger, BigInteger>(BigInteger::class.java, BigInteger::class.java, body) {

    override fun doEvaluate(value: BigInteger): BigInteger {
        return value.negate()
    }

    override fun constructWithBody(newBody: Term<BigInteger>): Term<BigInteger> {
        return IntegerNegationTerm(newBody)
    }

    override fun toString(): String {
        return "-$body"
    }

}

class RealNegationTerm(
    body: Term<Double>,
) : UnaryTerm<Double, Double>(Double::class.javaObjectType, Double::class.javaObjectType, body) {

    override fun doEvaluate(value: Double): Double {
        return -value
    }

    override fun constructWithBody(newBody: Term<Double>): Term<Double> {
        return RealNegationTerm(newBody)
    }

    override fun toString(): String {
        return "-$body"
    }

}

class IntegerToRealTerm(
    body: Term<BigInteger>,
) : UnaryTerm<Double, BigInteger>(Double::class.javaObjectType, BigInteger::class.java, body) {

    override fun doEvaluate(value: BigInteger): Double {
        return value.toDouble()
    }

    override fun constructWithBody(newBody: Term<BigInteger>): Term<Double> {
        return IntegerToRealTerm(newBody)
    }

    override fun toString(): String {
        return "real($body)"
    }

}

// Refinery counts in Java integers, which no model reaches the limit of
class CountToIntegerTerm(
    body: Term<Int>,
) : UnaryTerm<BigInteger, Int>(BigInteger::class.java, Int::class.javaObjectType, body) {

    override fun doEvaluate(value: Int): BigInteger {
        return BigInteger.valueOf(value.toLong())
    }

    override fun constructWithBody(newBody: Term<Int>): Term<BigInteger> {
        return CountToIntegerTerm(newBody)
    }

    override fun toString(): String {
        return "$body"
    }

}

object IntegerSumAggregator : StatelessAggregator<BigInteger, BigInteger> {

    override fun getResultType(): Class<BigInteger> {
        return BigInteger::class.java
    }

    override fun getInputType(): Class<BigInteger> {
        return BigInteger::class.java
    }

    override fun getEmptyResult(): BigInteger {
        return BigInteger.ZERO
    }

    override fun add(
        current: BigInteger,
        value: BigInteger,
    ): BigInteger {
        return current + value
    }

    override fun remove(
        current: BigInteger,
        value: BigInteger,
    ): BigInteger {
        return current - value
    }

}

data class PatternRow(
    val values: List<Any>,
)

data class PatternRows(
    val rows: Set<PatternRow>,
)

class RowStartTerm<T>(
    valueType: Class<T>,
    body: Term<T>,
) : UnaryTerm<PatternRow, T>(PatternRow::class.java, valueType, body) {

    override fun doEvaluate(value: T & Any): PatternRow {
        return PatternRow(listOf(value))
    }

    override fun constructWithBody(newBody: Term<T>): Term<PatternRow> {
        return RowStartTerm(bodyType, newBody)
    }

}

class RowAppendTerm<T>(
    valueType: Class<T>,
    left: Term<PatternRow>,
    right: Term<T>,
) : BinaryTerm<PatternRow, PatternRow, T>(PatternRow::class.java, PatternRow::class.java, valueType, left, right) {

    override fun doEvaluate(
        row: PatternRow,
        value: T & Any,
    ): PatternRow {
        return PatternRow(row.values + value)
    }

    override fun constructWithSubTerms(
        newLeft: Term<PatternRow>,
        newRight: Term<T>,
    ): Term<PatternRow> {
        return RowAppendTerm(rightType, newLeft, newRight)
    }

}

// the result is a fresh value at every change, since Refinery compares the old result with the new one
object RowCollector : StatefulAggregator<PatternRows, PatternRow> {

    override fun getResultType(): Class<PatternRows> {
        return PatternRows::class.java
    }

    override fun getInputType(): Class<PatternRow> {
        return PatternRow::class.java
    }

    override fun createEmptyAggregate(): StatefulAggregate<PatternRows, PatternRow> {
        return Rows(LinkedHashMap())
    }

    private class Rows(
        private val counts: LinkedHashMap<PatternRow, Int>,
    ) : StatefulAggregate<PatternRows, PatternRow> {

        override fun add(value: PatternRow) {
            counts.merge(value, 1, Int::plus)
        }

        override fun remove(value: PatternRow) {
            counts.computeIfPresent(value) { _, count ->
                (count - 1).takeIf {
                    it > 0
                }
            }
        }

        override fun getResult(): PatternRows {
            return PatternRows(LinkedHashSet(counts.keys))
        }

        override fun isEmpty(): Boolean {
            return counts.isEmpty()
        }

        override fun deepCopy(): StatefulAggregate<PatternRows, PatternRow> {
            return Rows(LinkedHashMap(counts))
        }

    }

}
