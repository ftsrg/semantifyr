/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;

// the data a pattern reads are the single values of these types, which Refinery's terms compute on
public class PatternValueTypes {

    public enum Kind {
        INT,
        REAL,
        BOOL,
        STRING,
        ENUM,
    }

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Inject
    private MultiplicityRangeEvaluator multiplicityRangeEvaluator;

    public Kind kindOrNull(DomainDeclaration domain) {
        if (domain == null || domain.eIsProxy()) {
            return null;
        }
        if (domain instanceof EnumDeclaration) {
            return Kind.ENUM;
        }
        if (domain == builtinSymbolResolver.intDatatype(domain)) {
            return Kind.INT;
        }
        if (domain == builtinSymbolResolver.realDatatype(domain)) {
            return Kind.REAL;
        }
        if (domain == builtinSymbolResolver.boolDatatype(domain)) {
            return Kind.BOOL;
        }
        if (domain == builtinSymbolResolver.stringDatatype(domain)) {
            return Kind.STRING;
        }
        return null;
    }

    // an array of values has no single value to compare
    public Kind kindOrNull(FeatureDeclaration feature) {
        var typeSpecification = feature.getTypeSpecification();
        if (typeSpecification == null) {
            return null;
        }
        try {
            if (multiplicityRangeEvaluator.evaluate(typeSpecification).getUpperBound() > 1) {
                return null;
            }
        } catch (EvaluationFailureException _) {
            return null;
        }
        return kindOrNull(typeSpecification.getDomain());
    }
}
