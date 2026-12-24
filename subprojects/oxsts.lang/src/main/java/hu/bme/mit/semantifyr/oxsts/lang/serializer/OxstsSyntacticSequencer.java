/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.serializer;

import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticBinaryOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticUnaryOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.BooleanOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfThenElse;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NegationOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RangeExpression;
import java.util.List;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.RuleCall;
import org.eclipse.xtext.nodemodel.INode;
import org.eclipse.xtext.serializer.analysis.ISyntacticSequencerPDAProvider.ISynNavigable;

public class OxstsSyntacticSequencer extends AbstractOxstsSyntacticSequencer {

    @Override
    protected String getTRANSITIVE_CLOSUREToken(EObject semanticObject, RuleCall ruleCall, INode node) {
        return "+";
    }

    @Override
    protected void emit_PrimaryExpression_LeftParenthesisKeyword_3_0_a(
            EObject semanticObject, ISynNavigable transition, List<INode> nodes) {
        emitParenthesis(semanticObject, transition, nodes);
    }

    private void emitParenthesis(EObject semanticObject, ISynNavigable transition, List<INode> nodes) {
        if (nodes == null && semanticObject instanceof IfThenElse && isOperand(semanticObject)) {
            acceptUnassignedKeyword(
                    grammarAccess.getPrimaryExpressionAccess().getLeftParenthesisKeyword_3_0(), "(", null);
        } else {
            acceptNodes(transition, nodes);
        }
    }

    private boolean isOperand(EObject expression) {
        return switch (expression.eContainer()) {
            case ComparisonOperator _ -> true;
            case ArithmeticBinaryOperator _ -> true;
            case BooleanOperator _ -> true;
            case RangeExpression _ -> true;
            case ArithmeticUnaryOperator _ -> true;
            case NegationOperator _ -> true;
            case null, default -> false;
        };
    }
}
