/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.assistedinject.Assisted
import com.google.inject.assistedinject.AssistedInject
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternExpression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference
import tools.refinery.logic.Constraint
import tools.refinery.logic.dnf.Dnf
import tools.refinery.logic.literal.CallPolarity
import tools.refinery.logic.literal.Literal
import tools.refinery.logic.literal.Literals
import tools.refinery.logic.term.NodeVariable
import tools.refinery.logic.term.Variable

class ClauseCompiler @AssistedInject constructor(
    @param:Assisted private val scope: ClauseScope,
    private val patternCompiler: PatternCompiler,
    private val termCompiler: TermCompiler,
    private val refinerySymbolProvider: RefinerySymbolProvider,
    private val patternTypeResolver: PatternTypeResolver,
    private val patternClauseAnalyzer: PatternClauseAnalyzer,
) {

    fun compile(clause: Conjunction): List<Literal> {
        return clause.literals.flatMap {
            compileLiteral(it)
        }
    }

    fun argumentsOf(atom: PatternAtom): List<Variable> {
        return atom.arguments.map {
            scope.variableOf(it, patternClauseAnalyzer.columnOrNull(it, scope.variant.readKinds())?.kind())
        }
    }

    fun constraintOf(atom: PatternAtom): Constraint {
        val relation = relationOf(atom)
        if (!atom.isTransitiveClosure) {
            return relation
        }
        val source = Variable.of("source")
        val target = Variable.of("target")
        return Dnf.builder("${relation.name()}+")
            .parameters(source, target)
            .clause(relation.call(CallPolarity.TRANSITIVE, source, target))
            .build()
    }

    private fun compileLiteral(literal: PatternExpression): List<Literal> {
        return when (literal) {
            is PatternAtom -> compileAtom(literal)
            is PatternComparison -> compileComparison(literal)
            else -> error("A pattern literal is a call or a comparison, not ${literal.eClass().name}")
        }
    }

    private fun compileAtom(atom: PatternAtom): List<Literal> {
        if (patternClauseAnalyzer.isNegatedAnyRead(atom)) {
            return compileNegatedAnyRead(atom)
        }
        val polarity = if (atom.isNegated) {
            CallPolarity.NEGATIVE
        } else {
            CallPolarity.POSITIVE
        }
        return listOf(constraintOf(atom).call(polarity, argumentsOf(atom)))
    }

    private fun compileNegatedAnyRead(atom: PatternAtom): List<Literal> {
        val feature = atom.symbol as FeatureDeclaration
        val value = atom.arguments.last()
        val kind = scope.variant.kinds()[value.variable]
            ?: return compileAbsenceTest(atom, absent = true)
        val holder = termCompiler.holderOf(atom, feature, scope)
        return listOf(refinerySymbolProvider.valueViewOf(feature, kind).call(CallPolarity.NEGATIVE, holder + scope.variableOf(value, kind)))
    }

    private fun relationOf(atom: PatternAtom): Constraint {
        return when (val symbol = atom.symbol) {
            is PatternDeclaration -> patternCompiler.dnfOf(symbol)
            is ClassDeclaration -> refinerySymbolProvider.classViewOf(symbol)
            is FeatureDeclaration -> {
                if (OxstsUtils.isDerivedByPattern(symbol)) {
                    patternCompiler.dnfOf(symbol)
                } else if (patternTypeResolver.readsAsTruth(symbol, atom.arguments.size)) {
                    refinerySymbolProvider.truthViewOf(symbol)
                } else if (patternTypeResolver.holdsValue(symbol)) {
                    refinerySymbolProvider.valueViewOf(symbol, termCompiler.readKindOf(atom, symbol, scope))
                } else {
                    refinerySymbolProvider.linkViewOf(symbol)
                }
            }
            else -> error("A pattern calls a class, a feature, or a pattern, not '${symbol.name}'")
        }
    }

    private fun compileComparison(comparison: PatternComparison): List<Literal> {
        val absence = OxstsUtils.absenceTestedAtomOrNull(comparison)
        if (absence != null) {
            return compileAbsenceTest(absence, comparison.op == ComparisonOp.EQ)
        }
        val left = comparison.left
        val right = comparison.right
        if (left is PatternVariableReference && right is PatternVariableReference && scope.kindOf(left.variable) == PatternType.Kind.NODE) {
            val leftNode = scope.variableOf(left, null) as NodeVariable
            val rightNode = scope.variableOf(right, null) as NodeVariable
            return when (comparison.op) {
                ComparisonOp.EQ -> listOf(leftNode.isEquivalent(rightNode))
                ComparisonOp.NOT_EQ -> listOf(leftNode.notEquivalent(rightNode))
                else -> error("Instances are compared with '==' and '!=' only")
            }
        }
        val literals = mutableListOf<Literal>()
        val assigned = scope.variant.assignments()[comparison]
        if (assigned != null) {
            val value = termCompiler.compile(OxstsUtils.assignedValueOf(comparison, assigned), scope, literals)
            val kind = scope.kindOf(assigned.variable)
            val variable = scope.variableOf(assigned, kind).asDataVariable(RefineryValueConverter.valueClassOf(kind))
            literals += variable.assign(termCompiler.assignedTermOf(value, kind).untypedTerm())
            return literals
        }
        val leftTerm = termCompiler.compile(left, scope, literals)
        val rightTerm = termCompiler.compile(right, scope, literals)
        if (patternClauseAnalyzer.comparesAcrossKinds(comparison, scope.variant)) {
            return literals
        }
        literals += Literals.check(termCompiler.comparisonOf(comparison.op, leftTerm, rightTerm))
        return literals
    }

    private fun compileAbsenceTest(
        atom: PatternAtom,
        absent: Boolean,
    ): List<Literal> {
        val feature = atom.symbol as FeatureDeclaration
        val holder = termCompiler.holderOf(atom, feature, scope)
        val readKind = scope.variant.readKinds()[atom]
        val declaredKind = termCompiler.declaredKindOf(feature)
        val kinds = when {
            readKind != null -> listOf(readKind)
            declaredKind == PatternType.Kind.ANY -> PatternType.Kind.concreteValues()
            else -> listOf(declaredKind)
        }
        val polarity = if (absent) {
            CallPolarity.NEGATIVE
        } else {
            CallPolarity.POSITIVE
        }
        return kinds.map {
            refinerySymbolProvider.valueViewOf(feature, it).call(polarity, holder + ClauseScope.freshVariable("value", it))
        }
    }

    interface Factory {
        fun create(scope: ClauseScope): ClauseCompiler
    }

}
