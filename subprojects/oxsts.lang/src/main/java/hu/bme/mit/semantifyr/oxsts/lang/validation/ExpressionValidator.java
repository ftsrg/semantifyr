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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CastExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.SelfReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TemporalOperator;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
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
