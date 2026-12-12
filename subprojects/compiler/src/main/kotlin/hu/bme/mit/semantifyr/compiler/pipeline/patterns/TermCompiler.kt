/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternConstant
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternUnary
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference
import hu.bme.mit.semantifyr.oxsts.model.oxsts.UnaryOp
import tools.refinery.logic.literal.CallPolarity
import tools.refinery.logic.literal.Literal
import tools.refinery.logic.term.ConstantTerm
import tools.refinery.logic.term.Term
import tools.refinery.logic.term.Variable
import tools.refinery.logic.term.comparable.EqTerm
import tools.refinery.logic.term.comparable.GreaterEqTerm
import tools.refinery.logic.term.comparable.GreaterTerm
import tools.refinery.logic.term.comparable.LessEqTerm
import tools.refinery.logic.term.comparable.LessTerm
import tools.refinery.logic.term.comparable.NotEqTerm
import tools.refinery.logic.term.real.RealTerms
import java.math.BigInteger

class TermCompiler @Inject constructor(
    private val aggregationCompilerFactory: AggregationCompiler.Factory,
    private val refinerySymbolProvider: RefinerySymbolProvider,
    private val patternTypeResolver: PatternTypeResolver,
) {

    fun compile(
        expression: PatternExpression,
        scope: ClauseScope,
        literals: MutableList<Literal>,
    ): CompiledTerm {
        return when (expression) {
            is PatternConstant -> compileConstant(expression)
            is PatternVariableReference -> compileVariable(expression, scope)
            is PatternAtom -> compileRead(expression, scope, literals)
            is PatternUnary -> {
                val body = compile(expression.body, scope, literals)
                if (expression.op == UnaryOp.PLUS) {
                    body
                } else {
                    negate(body)
                }
            }
            is PatternArithmetic -> compileArithmetic(expression, scope, literals)
            is PatternAggregation -> aggregationCompilerFactory.create(expression, scope).compile(literals)
            else -> error("A pattern term is a value, a data feature, arithmetic or an aggregation, not ${expression.eClass().name}")
        }
    }

    fun assignedTermOf(
        value: CompiledTerm,
        kind: PatternType.Kind,
    ): CompiledTerm {
        check(kind.accepts(value.kind)) {
            "A ${value.kind} term is no $kind"
        }
        if (kind != PatternType.Kind.REAL) {
            return value
        }
        // -0.0 + 0.0 is 0.0: a variable joins by equals, so it takes a real normalized as the store's are
        return CompiledTerm(RealTerms.add(value.toRealTerm(), RealTerms.constant(0.0)), PatternType.Kind.REAL)
    }

    fun comparisonOf(
        operator: ComparisonOp,
        left: CompiledTerm,
        right: CompiledTerm,
    ): Term<Boolean> {
        return when (left.kind.promotedWithOrNull(right.kind)) {
            PatternType.Kind.INT -> integerComparisonOf(operator, left.integerTerm(), right.integerTerm())
            PatternType.Kind.REAL -> RealComparisonTerm(operator, left.toRealTerm(), right.toRealTerm())
            else -> {
                val valueClass = RefineryValueConverter.valueClassOf(left.kind)
                when (operator) {
                    ComparisonOp.EQ -> EqTerm(valueClass, left.untypedTerm(), right.untypedTerm())
                    ComparisonOp.NOT_EQ -> NotEqTerm(valueClass, left.untypedTerm(), right.untypedTerm())
                    else -> error("Only numbers are ordered")
                }
            }
        }
    }

    fun holderOf(
        atom: PatternAtom,
        feature: FeatureDeclaration,
        scope: ClauseScope,
    ): List<Variable> {
        return atom.arguments.zip(listOfNotNull(patternTypeResolver.holderTypeOrNull(feature))) { argument, type ->
            scope.variableOf(argument, type.kind())
        }
    }

    fun readKindOf(
        atom: PatternAtom,
        feature: FeatureDeclaration,
        scope: ClauseScope,
    ): PatternType.Kind {
        return scope.variant.readKinds()[atom] ?: declaredKindOf(feature)
    }

    fun declaredKindOf(feature: FeatureDeclaration): PatternType.Kind {
        return checkNotNull(patternTypeResolver.heldTypeOrNull(feature)) {
            "Feature '${feature.name}' holds no value a pattern reads"
        }.kind()
    }

    private fun compileConstant(constant: PatternConstant): CompiledTerm {
        val value = RefineryValueConverter.valueOfLiteral(constant.value)
        val kind = RefineryValueConverter.kindOf(value)
        return CompiledTerm(ConstantTerm(RefineryValueConverter.valueClassOf(kind), value), kind)
    }

    private fun compileVariable(
        reference: PatternVariableReference,
        scope: ClauseScope,
    ): CompiledTerm {
        val kind = scope.kindOf(reference.variable)
        if (kind == PatternType.Kind.NODE) {
            error("Variable '${reference.variable.name}' stands for an instance, not a value")
        }
        return CompiledTerm(scope.variableOf(reference, kind).asDataVariable(RefineryValueConverter.valueClassOf(kind)), kind)
    }

    private fun compileRead(
        atom: PatternAtom,
        scope: ClauseScope,
        literals: MutableList<Literal>,
    ): CompiledTerm {
        val feature = atom.symbol as FeatureDeclaration
        val kind = readKindOf(atom, feature, scope)
        val value = ClauseScope.freshVariable(feature.name, kind).asDataVariable(RefineryValueConverter.valueClassOf(kind))
        literals += refinerySymbolProvider.valueViewOf(feature, kind).call(CallPolarity.POSITIVE, holderOf(atom, feature, scope) + value)
        return CompiledTerm(value, kind)
    }

    private fun negate(term: CompiledTerm): CompiledTerm {
        return when (term.kind) {
            PatternType.Kind.INT -> CompiledTerm(IntegerNegationTerm(term.integerTerm()), PatternType.Kind.INT)
            PatternType.Kind.REAL -> CompiledTerm(RealTerms.minus(term.toRealTerm()), PatternType.Kind.REAL)
            else -> error("A ${term.kind} term has no sign")
        }
    }

    private fun compileArithmetic(
        arithmetic: PatternArithmetic,
        scope: ClauseScope,
        literals: MutableList<Literal>,
    ): CompiledTerm {
        val left = compile(arithmetic.left, scope, literals)
        val right = compile(arithmetic.right, scope, literals)
        return when (left.kind.promotedWithOrNull(right.kind)) {
            PatternType.Kind.INT -> CompiledTerm(IntegerArithmeticTerm(arithmetic.op, left.integerTerm(), right.integerTerm()), PatternType.Kind.INT)
            PatternType.Kind.REAL -> CompiledTerm(realArithmeticOf(arithmetic.op, left.toRealTerm(), right.toRealTerm()), PatternType.Kind.REAL)
            else -> error("Arithmetic computes on numbers, not on ${left.kind} and ${right.kind}")
        }
    }

    private fun realArithmeticOf(
        operator: ArithmeticOp,
        left: Term<Double>,
        right: Term<Double>,
    ): Term<Double> {
        return when (operator) {
            ArithmeticOp.ADD -> RealTerms.add(left, right)
            ArithmeticOp.SUB -> RealTerms.sub(left, right)
            ArithmeticOp.MUL -> RealTerms.mul(left, right)
            ArithmeticOp.DIV -> RealDivisionTerm(left, right)
        }
    }

    private fun integerComparisonOf(
        operator: ComparisonOp,
        left: Term<BigInteger>,
        right: Term<BigInteger>,
    ): Term<Boolean> {
        val type = BigInteger::class.java
        return when (operator) {
            ComparisonOp.LESS -> LessTerm(type, left, right)
            ComparisonOp.LESS_EQ -> LessEqTerm(type, left, right)
            ComparisonOp.GREATER -> GreaterTerm(type, left, right)
            ComparisonOp.GREATER_EQ -> GreaterEqTerm(type, left, right)
            ComparisonOp.EQ -> EqTerm(type, left, right)
            ComparisonOp.NOT_EQ -> NotEqTerm(type, left, right)
        }
    }

}
