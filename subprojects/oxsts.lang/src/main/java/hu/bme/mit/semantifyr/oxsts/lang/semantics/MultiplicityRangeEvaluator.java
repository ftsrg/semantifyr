/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ConstantExpressionEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.ExpressionEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OnResourceSetChangeEvictingCache;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DefiniteMultiplicity;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RangeExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TypeSpecification;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.UnboundedMultiplicity;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.util.Tuples;

public class MultiplicityRangeEvaluator {
    private static final String CACHE_KEY =
            "hu.bme.mit.semantifyr.oxsts.lang.semantics.MultiplicityRangeEvaluator.CACHE_KEY";

    @Inject
    private OnResourceSetChangeEvictingCache cache;

    @Inject
    protected ConstantExpressionEvaluatorProvider constantExpressionEvaluatorProvider;

    public RangeEvaluation evaluate(TypeSpecification typeSpecification) {
        return cache.get(
                Tuples.create(CACHE_KEY, typeSpecification),
                typeSpecification.eResource(),
                () -> compute(typeSpecification));
    }

    public RangeEvaluation evaluateOrNull(TypeSpecification typeSpecification) {
        try {
            return evaluate(typeSpecification);
        } catch (EvaluationFailureException | IllegalArgumentException e) {
            return null;
        }
    }

    protected RangeEvaluation compute(TypeSpecification typeSpecification) {
        var multiplicity = typeSpecification.getMultiplicity();

        return switch (multiplicity) {
            case null -> RangeEvaluation.ONE; // implicit multiplicity
            case UnboundedMultiplicity ignored -> RangeEvaluation.UNBOUNDED;
            case DefiniteMultiplicity definiteMultiplicity -> compute(definiteMultiplicity);
            default -> throw new IllegalArgumentException("Unexpected type of multiplicity!");
        };
    }

    protected RangeEvaluation compute(DefiniteMultiplicity definiteMultiplicity) {
        ExpressionEvaluation evaluation;
        try {
            evaluation = constantExpressionEvaluatorProvider.evaluate(definiteMultiplicity.getExpression());
        } catch (EvaluationFailureException e) {
            if (!holdsValues(definiteMultiplicity) || namesUnresolvedElement(definiteMultiplicity.getExpression())) {
                throw e;
            }
            return RangeEvaluation.perInstance(lowerBoundOf(definiteMultiplicity.getExpression()));
        }

        if (evaluation instanceof RangeEvaluation rangeEvaluation) {
            return rangeEvaluation;
        }

        if (evaluation instanceof IntegerEvaluation(int value)) {
            return RangeEvaluation.of(value, value);
        }

        throw new IllegalArgumentException("Expression could not be evaluated to a range!");
    }

    private static boolean namesUnresolvedElement(Expression expression) {
        return EcoreUtil2.eAllOfType(expression, ElementReference.class).stream()
                        .anyMatch(reference -> {
                            return reference.getElement() == null
                                    || reference.getElement().eIsProxy();
                        })
                || EcoreUtil2.eAllOfType(expression, NavigationSuffixExpression.class).stream()
                        .anyMatch(navigation -> {
                            return navigation.getMember() == null
                                    || navigation.getMember().eIsProxy();
                        });
    }

    private static boolean holdsValues(DefiniteMultiplicity definiteMultiplicity) {
        var holder = definiteMultiplicity.eContainer() == null
                ? null
                : definiteMultiplicity.eContainer().eContainer();
        return holder instanceof VariableDeclaration || holder instanceof ParameterDeclaration;
    }

    private long lowerBoundOf(Expression expression) {
        if (!(expression instanceof RangeExpression range)) {
            return 1;
        }
        try {
            if (constantExpressionEvaluatorProvider.evaluate(range.getLeft()) instanceof IntegerEvaluation(int value)) {
                return value;
            }
        } catch (EvaluationFailureException e) {
            return 1;
        }
        return 1;
    }
}
