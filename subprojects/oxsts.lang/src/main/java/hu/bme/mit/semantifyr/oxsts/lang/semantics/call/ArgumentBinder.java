/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.call;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.MultiplicityRangeEvaluator;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Argument;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

public class ArgumentBinder {

    @Inject
    private MultiplicityRangeEvaluator multiplicityRangeEvaluator;

    public ArgumentBinding bind(List<Argument> arguments, List<ParameterDeclaration> parameters) {
        var boundArguments = new ArrayList<Argument>();
        var unboundRequired = new ArrayList<ParameterDeclaration>();
        for (int i = 0; i < parameters.size(); i++) {
            var parameter = parameters.get(i);
            var argument = OxstsUtils.getArgumentFor(arguments, parameter, i);
            boundArguments.add(argument);
            if (argument == null && !isOptional(parameter)) {
                unboundRequired.add(parameter);
            }
        }

        Argument firstNamed = null;
        var positionalAfterNamed = new ArrayList<Argument>();
        var boundTwice = new ArrayList<Argument>();
        var boundNames = new LinkedHashSet<String>();
        for (int i = 0; i < arguments.size(); i++) {
            var argument = arguments.get(i);
            var named = argument.getParameter();
            if (named == null) {
                if (firstNamed != null) {
                    positionalAfterNamed.add(argument);
                } else if (i < parameters.size()) {
                    boundNames.add(parameters.get(i).getName());
                }
                continue;
            }
            if (firstNamed == null) {
                firstNamed = argument;
            }
            if (!named.eIsProxy() && !boundNames.add(named.getName())) {
                boundTwice.add(argument);
            }
        }

        return new ArgumentBinding(
                boundArguments,
                arguments.size() > parameters.size(),
                firstNamed,
                positionalAfterNamed,
                boundTwice,
                unboundRequired);
    }

    public boolean isOptional(ParameterDeclaration parameter) {
        var typeSpecification = parameter.getTypeSpecification();
        if (typeSpecification == null) {
            return false;
        }
        try {
            return multiplicityRangeEvaluator.evaluate(typeSpecification).getLowerBound() == 0;
        } catch (EvaluationFailureException | IllegalArgumentException _) {
            // a bound that does not evaluate carries its own diagnostic
            return false;
        }
    }
}
