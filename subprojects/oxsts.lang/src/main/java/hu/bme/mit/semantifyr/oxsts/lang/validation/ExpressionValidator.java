/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ConstantExpressionEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RealEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AG;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticBinaryOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.BooleanOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.BooleanOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CastExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SelfReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TemporalOperator;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.Keyword;
import org.eclipse.xtext.nodemodel.ICompositeNode;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class ExpressionValidator extends ComposedOxstsValidator {

    @Inject
    private ConstantExpressionEvaluatorProvider constantExpressionEvaluatorProvider;

    @Check
    public void checkSelfInsideClass(SelfReference selfReference) {
        if (selfReference.getClass_() == null
                && EcoreUtil2.getContainerOfType(selfReference, ClassDeclaration.class) == null
                && EcoreUtil2.getRootContainer(selfReference) instanceof OxstsModelPackage) {
            acceptError(
                    "'self' is the instance of the enclosing class, and this expression is in no class.",
                    selfReference,
                    OxstsIssueCodes.SELF_OUTSIDE_CLASS);
        }
    }

    @Check
    public void checkConstantDivisor(ArithmeticBinaryOperator operator) {
        if (operator.getOp() != ArithmeticOp.DIV || evaluateModalitySafely(operator.getRight()) != Modality.CONSTANT) {
            return;
        }
        try {
            var divisor = constantExpressionEvaluatorProvider.evaluate(operator.getRight());
            if (divisor instanceof IntegerEvaluation(int integer) && integer == 0
                    || divisor instanceof RealEvaluation(double real) && real == 0.0) {
                acceptError("The divisor is zero.", operator.getRight(), OxstsIssueCodes.DIVISION_BY_ZERO);
            }
        } catch (EvaluationFailureException _) {
            // a divisor that does not evaluate is assumed nonzero when the model runs
        }
    }

    // Temporary, for one release: until 2026-11-01 the three operators shared one level and read left to right.
    @Check
    public void checkMixedBooleanOperators(BooleanOperator operator) {
        var leftNode = NodeModelUtils.findActualNodeFor(operator.getLeft());
        var rightNode = NodeModelUtils.findActualNodeFor(operator.getRight());
        if (leftNode == null || rightNode == null) {
            return;
        }
        var leftMixed = isMixedWithoutParentheses(operator.getLeft(), leftNode, operator.getOp());
        var rightMixed = isMixedWithoutParentheses(operator.getRight(), rightNode, operator.getOp());
        if (!leftMixed && !rightMixed) {
            return;
        }
        var reading = operandText(leftNode, leftMixed)
                + " "
                + operatorText(operator.getOp())
                + " "
                + operandText(rightNode, rightMixed);
        acceptWarning(
                "`&&` binds tighter than `^^`, which binds tighter than `||`, so this reads as `"
                        + reading
                        + "`; until November 2026 the three read left to right. Add parentheses to say which reading you mean.",
                operator,
                OxstsPackage.Literals.BOOLEAN_OPERATOR__OP,
                -1,
                OxstsIssueCodes.MIXED_BOOLEAN_OPERATORS);
    }

    private static boolean isMixedWithoutParentheses(Expression operand, ICompositeNode node, BooleanOp op) {
        return operand instanceof BooleanOperator child && child.getOp() != op && !isWrappedInParentheses(node);
    }

    private static boolean isWrappedInParentheses(ICompositeNode node) {
        var depth = 0;
        var first = true;
        for (var leaf : node.getLeafNodes()) {
            if (leaf.isHidden()) {
                continue;
            }
            var keyword = leaf.getGrammarElement() instanceof Keyword grammarKeyword ? grammarKeyword.getValue() : null;
            if (first) {
                if (!"(".equals(keyword)) {
                    return false;
                }
                first = false;
            } else if (depth == 0) {
                return false;
            }
            if ("(".equals(keyword)) {
                depth++;
            } else if (")".equals(keyword)) {
                depth--;
            }
        }
        return !first;
    }

    private static String operandText(ICompositeNode node, boolean parenthesize) {
        var text = NodeModelUtils.getTokenText(node);
        return parenthesize ? "(" + text + ")" : text;
    }

    private static String operatorText(BooleanOp op) {
        return switch (op) {
            case AND -> "&&";
            case OR -> "||";
            case XOR -> "^^";
        };
    }

    @Check
    public void checkTemporalOperatorPlacement(TemporalOperator operator) {
        var keyword = operator instanceof AG ? "AG" : "EF";
        if (EcoreUtil2.getContainerOfType(operator.eContainer(), TemporalOperator.class) != null) {
            acceptError(
                    "Temporal operator `"
                            + keyword
                            + "` cannot be nested in another temporal operator; a temporal operator is only allowed as the whole expression a property returns.",
                    operator,
                    OxstsIssueCodes.MISPLACED_TEMPORAL_OPERATOR);
            return;
        }
        EObject root = operator;
        while (root.eContainer() instanceof CastExpression cast && cast.getBody() == root) {
            root = cast;
        }
        if (root.eContainmentFeature() != OxstsPackage.Literals.PROPERTY_DECLARATION__EXPRESSION) {
            acceptError(
                    "Temporal operator `" + keyword + "` is only allowed as the whole expression a property returns.",
                    operator,
                    OxstsIssueCodes.MISPLACED_TEMPORAL_OPERATOR);
        }
    }
}
