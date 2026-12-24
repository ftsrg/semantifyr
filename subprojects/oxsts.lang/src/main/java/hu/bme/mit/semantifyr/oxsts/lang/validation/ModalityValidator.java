/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.StaticEvaluationPositions;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ConstantExpressionEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.InvalidTypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Argument;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticUnaryOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ForOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RangeExpression;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.resource.ILocationInFileProvider;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class ModalityValidator extends ComposedOxstsValidator {

    @Inject
    private StaticEvaluationPositions staticEvaluationPositions;

    @Inject
    private ConstantExpressionEvaluatorProvider constantExpressionEvaluatorProvider;

    @Inject
    private ILocationInFileProvider locationInFileProvider;

    @Check
    public void checkStaticPositionModality(Expression expression) {
        if (!staticEvaluationPositions.isOutermost(expression)) {
            return;
        }
        var position = staticEvaluationPositions.positionOf(expression);
        // an unresolved name carries its own linking diagnostic
        if (position == null || OxstsUtils.namesUnresolvedElement(expression)) {
            return;
        }
        var actual = evaluateModalitySafely(expression);
        if (actual == null || actual.isAtMost(position.bound())) {
            return;
        }
        var messagePrefix = switch (position) {
            case FEATURE_BINDING -> "Feature bound expression must be evaluable at compile time";
            case INLINE_IF_GUARD -> "`inline if` guard must be evaluable at compile time";
            case INLINE_FOR_RANGE -> "`inline for` range expression must be evaluable at compile time";
            case VARIABLE_INITIALIZER -> "Variable initializer must be evaluable at compile time";
            case MULTIPLICITY_BOUND -> "Multiplicity bound must be evaluable at compile time";
            case STATIC_ARGUMENT ->
                "The argument of static parameter '"
                        + staticEvaluationPositions
                                .staticParameterOf((Argument) expression.eContainer())
                                .getName()
                        + "' must be evaluable at compile time";
            case PATTERN_ARGUMENT -> "The argument of a pattern call must be evaluable at compile time";
            case ANNOTATION_ARGUMENT -> "Annotation argument must be a constant, annotations have no instance context";
        };
        acceptError(
                messagePrefix + " (got modality " + actual + ").",
                expression,
                OxstsIssueCodes.EXPRESSION_MODALITY_TOO_HIGH);
    }

    @Check
    public void checkRuntimeOperationCouldBeInline(Operation operation) {
        Expression compileTimeCandidate;
        String candidateName;
        if (operation instanceof IfOperation ifOperation) {
            compileTimeCandidate = ifOperation.getGuard();
            candidateName = "guard";
        } else if (operation instanceof ForOperation forOperation) {
            compileTimeCandidate = forOperation.getRangeExpression();
            candidateName = "range";
        } else {
            return;
        }
        if (compileTimeCandidate == null || EcoreUtil2.getContainerOfType(operation, InlinedOxsts.class) != null) {
            return;
        }
        var modality = evaluateModalitySafely(compileTimeCandidate);
        if (modality == null || !modality.isAtMost(Modality.COMPILE_TIME)) {
            return;
        }
        for (var leaf : NodeModelUtils.findActualNodeFor(operation).getLeafNodes()) {
            if (!leaf.isHidden()) {
                var keyword = leaf.getText();
                acceptInfo(
                        "`%s` could be `inline %s`: its %s is evaluable at compile time."
                                .formatted(keyword, keyword, candidateName),
                        operation,
                        leaf.getOffset(),
                        leaf.getLength(),
                        OxstsIssueCodes.COULD_BE_INLINE);
                return;
            }
        }
    }

    @Check
    public void checkConstantExpression(Expression expression) {
        if (!isFoldableConstant(expression)
                || (expression.eContainer() instanceof Expression container && isFoldableConstant(container))
                || EcoreUtil2.getContainerOfType(expression, InlinedOxsts.class) != null) {
            return;
        }
        var region = locationInFileProvider.getFullTextRegion(expression);
        acceptInfo(
                "The expression is constant and can be inlined as its value.",
                expression,
                region.getOffset(),
                region.getLength(),
                OxstsIssueCodes.CONSTANT_EXPRESSION);
    }

    private boolean isFoldableConstant(Expression expression) {
        if (expression instanceof LiteralExpression
                || expression instanceof ElementReference
                || expression instanceof RangeExpression
                || (expression instanceof ArithmeticUnaryOperator unary
                        && unary.getBody() instanceof LiteralExpression)) {
            return false;
        }
        if (evaluateModalitySafely(expression) != Modality.CONSTANT
                || evaluateTypeSafely(expression) instanceof InvalidTypeEvaluation) {
            return false;
        }
        try {
            return !(constantExpressionEvaluatorProvider.evaluate(expression) instanceof RangeEvaluation);
        } catch (EvaluationFailureException _) {
            return false;
        }
    }
}
