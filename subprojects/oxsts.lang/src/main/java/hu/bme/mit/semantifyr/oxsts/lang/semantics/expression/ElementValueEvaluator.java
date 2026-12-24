/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.expression;

import hu.bme.mit.semantifyr.oxsts.model.oxsts.Element;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

public abstract class ElementValueEvaluator<T> {

    private final Map<Element, T> evaluations = new ConcurrentHashMap<>();

    public T evaluate(Element element) {
        var evaluation = evaluations.get(element);

        // cannot use computeIfAbsent due to concurrent modification (recursive calL!)
        if (evaluation == null) {
            evaluation = visit(element);
            evaluations.put(element, evaluation);
        }

        return evaluation;
    }

    protected abstract T visit(Element element);
}
