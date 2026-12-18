/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.expression;

import hu.bme.mit.semantifyr.oxsts.model.oxsts.Element;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public abstract class ElementValueEvaluator<T> {

    private static final Object NULL_EVALUATION = new Object();

    private final Map<Element, Object> evaluations = new ConcurrentHashMap<>();
    protected final Set<Element> underEvaluation = new HashSet<>();

    public T evaluate(Element element) {
        var evaluation = evaluations.get(element);

        // cannot use computeIfAbsent due to concurrent modification (recursive calL!)
        if (evaluation == null) {
            if (!underEvaluation.add(element)) {
                throw new IllegalStateException("Circular dependency encountered during element value evaluation!");
            }

            try {
                evaluation = Objects.requireNonNullElse(visit(element), NULL_EVALUATION);
            } finally {
                underEvaluation.remove(element);
            }

            evaluations.put(element, evaluation);
        }

        if (evaluation == NULL_EVALUATION) {
            return null;
        }
        //noinspection unchecked
        return (T) evaluation;
    }

    protected abstract T visit(Element element);
}
