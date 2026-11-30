/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.call;

import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TypeSpecification;

public record CallHolder(
        NavigationSuffixExpression navigation,
        NamedElement member,
        TypeSpecification typeSpecification,
        RangeEvaluation range) {

    public boolean isManyValued() {
        return range.getUpperBound() == RangeEvaluation.INFINITY || range.getUpperBound() > 1;
    }
}
