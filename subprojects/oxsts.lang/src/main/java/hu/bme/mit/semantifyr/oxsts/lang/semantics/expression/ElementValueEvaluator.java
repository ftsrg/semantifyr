/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.expression;

import hu.bme.mit.semantifyr.oxsts.model.oxsts.Element;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public abstract class ElementValueEvaluator<T> {

    private static final Object NULL_EVALUATION = new Object();

    private final Map<Element, Object> evaluations = new ConcurrentHashMap<>();

    public T evaluate(Element element) {
        var evaluation = evaluations.get(element);

        // cannot use computeIfAbsent due to concurrent modification (recursive calL!)
        if (evaluation == null) {
            evaluation = Objects.requireNonNullElse(visit(element), NULL_EVALUATION);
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
