/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.call;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.MultiplicityRangeEvaluator;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.MetaConstantExpressionEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;

public class CallAnalysis {

    @Inject
    private MetaConstantExpressionEvaluatorProvider metaConstantExpressionEvaluatorProvider;

    @Inject
    private MultiplicityRangeEvaluator multiplicityRangeEvaluator;

    // null for a half-written navigation, which carries its own syntax or linking diagnostic
    public NamedElement calledDeclaration(CallSuffixExpression call) {
        if (call.getPrimary() instanceof NavigationSuffixExpression navigation
                && (navigation.getMember() == null || navigation.getMember().eIsProxy())) {
            return null;
        }
        return metaConstantExpressionEvaluatorProvider.evaluate(call.getPrimary());
    }

    // the feature, variable or parameter a call navigates through, null when there is none or its size does not
    // evaluate
    public CallHolder holder(CallSuffixExpression call) {
        if (!(call.getPrimary() instanceof NavigationSuffixExpression navigation)) {
            return null;
        }
        var member = switch (navigation.getPrimary()) {
            case ElementReference reference -> reference.getElement();
            case NavigationSuffixExpression holderNavigation -> holderNavigation.getMember();
            case null, default -> null;
        };
        var typeSpecification = switch (member) {
            case FeatureDeclaration feature -> feature.getTypeSpecification();
            case VariableDeclaration variable
            when !OxstsUtils.isLoopVariable(variable) -> variable.getTypeSpecification();
            case ParameterDeclaration parameter -> parameter.getTypeSpecification();
            case null, default -> null;
        };
        if (typeSpecification == null) {
            return null;
        }
        try {
            return new CallHolder(
                    navigation,
                    (NamedElement) member,
                    typeSpecification,
                    multiplicityRangeEvaluator.evaluate(typeSpecification));
        } catch (EvaluationFailureException | IllegalArgumentException e) {
            // a size that does not evaluate carries its own diagnostic
            return null;
        }
    }
}
