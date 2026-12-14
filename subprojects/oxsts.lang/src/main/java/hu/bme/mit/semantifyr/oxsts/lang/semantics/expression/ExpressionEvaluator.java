/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.expression;

import hu.bme.mit.semantifyr.oxsts.lang.utils.ExpressionVisitor;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

public abstract class ExpressionEvaluator<T> extends ExpressionVisitor<T> {

    protected final Map<Expression, T> evaluations = new HashMap<>();

    private final Deque<Expression> evaluating = new ArrayDeque<>();

    public T evaluate(Expression expression) {
        if (expression == null) {
            throw EvaluationFailureException.at(evaluating.peek(), "An operand is missing.");
        }
        var evaluation = evaluations.get(expression);

        // cannot use computeIfAbsent due to concurrent modification (recursive calL!)
        if (evaluation == null) {
            evaluating.push(expression);
            try {
                evaluation = visit(expression);
            } finally {
                evaluating.pop();
            }
            evaluations.put(expression, evaluation);
        }

        return evaluation;
    }
}
