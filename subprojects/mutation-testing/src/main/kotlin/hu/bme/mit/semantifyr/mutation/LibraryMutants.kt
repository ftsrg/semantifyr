/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.mutation

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.utils.eAllOfType
import hu.bme.mit.semantifyr.coverage.LibraryElement
import hu.bme.mit.semantifyr.coverage.Mutant
import hu.bme.mit.semantifyr.coverage.MutantKind
import hu.bme.mit.semantifyr.coverage.recording.LibraryCatalogue
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PropertyTypeHandler
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.ExpressionModalityEvaluatorProvider
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticBinaryOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssumptionOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.BooleanOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.BooleanOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ChoiceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.HavocOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineCall
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NegationOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SequenceOperation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TemporalOperator
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration
import org.eclipse.emf.common.util.Enumerator
import org.eclipse.emf.ecore.EObject
import org.eclipse.xtext.EcoreUtil2
import org.eclipse.xtext.nodemodel.util.NodeModelUtils

private val symbols = mapOf<Enumerator, String>(
    BooleanOp.AND to "&&",
    BooleanOp.OR to "||",
    ComparisonOp.LESS to "<",
    ComparisonOp.LESS_EQ to "<=",
    ComparisonOp.GREATER to ">",
    ComparisonOp.GREATER_EQ to ">=",
    ArithmeticOp.ADD to "+",
    ArithmeticOp.SUB to "-",
    ArithmeticOp.MUL to "*",
    ArithmeticOp.DIV to "/",
)

class SourceMutant(
    val mutant: Mutant,
    val declaration: EObject,
    val source: EObject,
)

fun idsOf(mutants: List<SourceMutant>): Set<String> {
    return mutants.map {
        it.mutant.id
    }.toSet()
}

class LibraryMutantsProvider @Inject constructor(
    private val propertyTypeHandler: PropertyTypeHandler,
    private val builtinSymbolResolver: BuiltinSymbolResolver,
    private val expressionModalityEvaluatorProvider: ExpressionModalityEvaluatorProvider,
    private val libraryPropertiesProvider: LibraryPropertiesProvider,
) {

    fun mutantsOf(catalogue: LibraryCatalogue, swapsNeighbors: Boolean): List<SourceMutant> {
        val elements = catalogue.library.elements.associateBy(LibraryElement::id)
        val onlyTraced = libraryPropertiesProvider.getPropertiesOnlyTraced(catalogue)
        val temporal = libraryPropertiesProvider.getTemporalProperties(catalogue)
        return catalogue.measuredElements.filter {
            it is TransitionDeclaration || (it is PropertyDeclaration && it !in onlyTraced)
        }.flatMap { declaration ->
            val identified = mutableMapOf<String, Int>()
            changesOf(declaration, swapsNeighbors).filterNot {
                declaration in temporal && !isBelowTemporalOperator(it.source)
            }.map { change ->
                val element = elements.getValue(
                    generateSequence(change.source) {
                        it.eContainer()
                    }.firstNotNullOf(catalogue::idOf),
                )
                val id = "${element.id}/${change.kind.wireName}"
                val occurrence = identified.merge(id, 1, Int::plus)
                val node = NodeModelUtils.findActualNodeFor(change.source)
                val mutant = Mutant(
                    id = if (occurrence == 1) {
                        id
                    } else {
                        "$id#$occurrence"
                    },
                    kind = change.kind,
                    element = element.id,
                    text = change.text,
                    replacement = change.replacement,
                    file = element.file,
                    firstLine = node.startLine,
                    lastLine = node.endLine,
                )
                SourceMutant(mutant, declaration, change.source)
            }
        }
    }

    private fun isBelowTemporalOperator(source: EObject): Boolean {
        return EcoreUtil2.getContainerOfType(source.eContainer(), TemporalOperator::class.java) != null
    }

    private class Change(
        val kind: MutantKind,
        val source: EObject,
        val text: String = NodeModelUtils.findActualNodeFor(source).text.trim().replace(Regex("\\s+"), " "),
        val replacement: String? = null,
    )

    // an outer change comes before the inner ones, so what it copies holds none of them
    private fun changesOf(declaration: EObject, swapsNeighbors: Boolean): List<Change> {
        val atoms = declaration.eAllOfType<EObject>().mapNotNull(::conditionOrNull).flatMap(::atomsOf).toSet()
        return declaration.eAllOfType<EObject>().flatMap {
            when (it) {
                is Operation -> operationChangesOf(it, swapsNeighbors)
                is Expression -> operatorChangesOf(it) + atomChangesOf(it, atoms)
                is TransitionDeclaration -> branchChangesOf(it.branches)
                else -> emptyList()
            }
        }.toList()
    }

    private fun conditionOrNull(element: EObject): Expression? {
        return when (element) {
            is AssumptionOperation -> element.expression
            is IfOperation -> element.guard
            is PropertyDeclaration -> element.expression.takeIf {
                propertyTypeHandler.getPropertyReturnType(element).domain === builtinSymbolResolver.boolDatatype(element)
            }
            else -> null
        }
    }

    private fun atomsOf(expression: Expression): List<Expression> {
        return when (expression) {
            is BooleanOperator -> atomsOf(expression.left) + atomsOf(expression.right)
            is NegationOperator -> atomsOf(expression.body)
            is TemporalOperator -> atomsOf(expression.body)
            else -> listOf(expression)
        }
    }

    private fun atomChangesOf(expression: Expression, atoms: Set<Expression>): List<Change> {
        if (expression !in atoms) {
            return emptyList()
        }
        return listOf(
            Change(MutantKind.True, expression),
            Change(MutantKind.False, expression),
        ).filter {
            it.text != it.kind.wireName
        }
    }

    private fun operationChangesOf(operation: Operation, swapsNeighbors: Boolean): List<Change> {
        return buildList {
            if (operation is AssignmentOperation || operation is HavocOperation || operation is InlineCall) {
                add(Change(MutantKind.Removed, operation))
            }
            if (operation is ChoiceOperation) {
                addAll(branchChangesOf(operation.branches))
            }
            if (swapsNeighbors && canSwapWithNext(operation)) {
                add(Change(MutantKind.Swapped, operation))
            }
        }
    }

    private fun canSwapWithNext(operation: Operation): Boolean {
        return listOf(operation, nextOf(operation)).none {
            it == null || it is LocalVarDeclarationOperation
        }
    }

    private fun branchChangesOf(branches: List<SequenceOperation>): List<Change> {
        if (branches.size < 2) {
            return emptyList()
        }
        return branches.mapIndexed { index, branch ->
            Change(MutantKind.RemovedBranch, branch, "branch ${index + 1}")
        }
    }

    private fun operatorChangesOf(expression: Expression): List<Change> {
        if (expressionModalityEvaluatorProvider.evaluate(expression) != Modality.RUNTIME || isRangeOfLoop(expression)) {
            return emptyList()
        }
        val (op, replacement) = when (expression) {
            is BooleanOperator -> expression.op to replacementOf(expression.op)
            is ComparisonOperator -> expression.op to replacementOf(expression.op)
            is ArithmeticBinaryOperator -> expression.op to replacementOf(expression.op)
            else -> return emptyList()
        }
        if (replacement == null) {
            return emptyList()
        }
        return listOf(Change(MutantKind.Operator, expression, symbols.getValue(op), symbols.getValue(replacement)))
    }

    // no backend takes a loop whose range reads the selector
    private fun isRangeOfLoop(expression: Expression): Boolean {
        return generateSequence<EObject>(expression) {
            it.eContainer()
        }.zipWithNext().any { (inner, outer) ->
            outer is ForOperation && outer.rangeExpression === inner
        }
    }
}

fun nextOf(operation: Operation): Operation? {
    val sequence = operation.eContainer() as? SequenceOperation ?: return null
    return sequence.steps.getOrNull(sequence.steps.indexOf(operation) + 1)
}

fun replacementOf(op: BooleanOp): BooleanOp? {
    return when (op) {
        BooleanOp.AND -> BooleanOp.OR
        BooleanOp.OR -> BooleanOp.AND
        BooleanOp.XOR -> null
    }
}

fun replacementOf(op: ComparisonOp): ComparisonOp? {
    return when (op) {
        ComparisonOp.LESS -> ComparisonOp.LESS_EQ
        ComparisonOp.LESS_EQ -> ComparisonOp.LESS
        ComparisonOp.GREATER -> ComparisonOp.GREATER_EQ
        ComparisonOp.GREATER_EQ -> ComparisonOp.GREATER
        ComparisonOp.EQ, ComparisonOp.NOT_EQ -> null
    }
}

fun replacementOf(op: ArithmeticOp): ArithmeticOp {
    return when (op) {
        ArithmeticOp.ADD -> ArithmeticOp.SUB
        ArithmeticOp.SUB -> ArithmeticOp.ADD
        ArithmeticOp.MUL -> ArithmeticOp.ADD
        ArithmeticOp.DIV -> ArithmeticOp.MUL
    }
}
