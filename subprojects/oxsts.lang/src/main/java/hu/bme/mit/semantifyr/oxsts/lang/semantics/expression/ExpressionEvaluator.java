/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.expression;

import hu.bme.mit.semantifyr.oxsts.lang.utils.ExpressionVisitor;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public abstract class ExpressionEvaluator<T> extends ExpressionVisitor<T> {

    private static final Object NULL_EVALUATION = new Object();

    private final Map<Expression, Object> evaluations = new ConcurrentHashMap<>();

    public T evaluate(Expression expression) {
        if (expression == null) {
            throw new EvaluationFailureException("An operand is missing.");
        }
        var evaluation = evaluations.get(expression);

        // cannot use computeIfAbsent due to concurrent modification (recursive calL!)
        if (evaluation == null) {
            evaluation = Objects.requireNonNullElse(visit(expression), NULL_EVALUATION);
            evaluations.put(expression, evaluation);
        }

        if (evaluation == NULL_EVALUATION) {
            return null;
        }
        //noinspection unchecked
        return (T) evaluation;
    }
}
