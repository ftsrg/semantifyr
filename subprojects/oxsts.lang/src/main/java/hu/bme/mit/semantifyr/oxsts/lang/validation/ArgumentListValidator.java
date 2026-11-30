/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.call.ArgumentBinder;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.call.ArgumentBinding;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Argument;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import java.util.List;
import java.util.stream.Collectors;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;

// The argument lists of calls and annotations, which bind alike.
public abstract class ArgumentListValidator extends ComposedOxstsValidator {

    @Inject
    protected ArgumentBinder argumentBinder;

    protected void checkArgumentCount(ArgumentBinding binding, int argumentCount, int parameterCount, EObject host) {
        if (binding.excessArguments()) {
            acceptError(
                    "Expected at most " + parameterCount + " arguments, found " + argumentCount + ".",
                    host,
                    OxstsIssueCodes.INVALID_CALL_ARGUMENTS_COUNT);
            return;
        }
        // a positional argument after a named one has its own error and binds nothing
        if (!binding.positionalAfterNamed().isEmpty()
                || binding.unboundRequired().isEmpty()) {
            return;
        }
        var unbound = binding.unboundRequired().stream()
                .map(ParameterDeclaration::getName)
                .toList();
        var quoted = unbound.stream()
                .map(name -> {
                    return "'" + name + "'";
                })
                .collect(Collectors.joining(", "));
        acceptError(
                unbound.size() == 1
                        ? "Missing an argument for the required parameter " + quoted + "."
                        : "Missing arguments for the required parameters " + quoted + ".",
                host,
                OxstsIssueCodes.INVALID_CALL_ARGUMENTS_COUNT,
                unbound.toArray(String[]::new));
    }

    protected void checkArgumentBindings(ArgumentBinding binding) {
        for (var argument : binding.positionalAfterNamed()) {
            acceptError(
                    "Positional argument follows the named argument '"
                            + parameterNameAsWritten(binding.firstNamed())
                            + "'. Every named argument must follow all positional arguments.",
                    argument,
                    OxstsIssueCodes.POSITIONAL_ARGUMENT_AFTER_NAMED);
        }
        for (var argument : binding.boundTwice()) {
            var name = argument.getParameter().getName();
            acceptError(
                    "Parameter '"
                            + name
                            + "' is already bound by an earlier argument. A parameter is bound at most once, by position or by name.",
                    argument,
                    OxstsIssueCodes.PARAMETER_BOUND_TWICE,
                    name);
        }
    }

    protected void checkArgumentTypes(ArgumentBinding binding, List<ParameterDeclaration> parameters) {
        for (int i = 0; i < parameters.size(); i++) {
            var argument = binding.boundArguments().get(i);
            if (argument != null) {
                checkArgumentAssignableToParameter(argument, parameters.get(i));
            }
        }
    }

    private void checkArgumentAssignableToParameter(Argument argument, ParameterDeclaration parameter) {
        if (parameter == null || parameter.eIsProxy() || parameter.getTypeSpecification() == null) {
            return;
        }
        var expression = argument.getExpression();
        if (expression == null) {
            return;
        }
        var expressionType = evaluateTypeSafely(expression);
        if (expressionType == null) {
            return;
        }
        var parameterType = declaredType(parameter, parameter.getTypeSpecification());
        // a clock argument or parameter is refused by the clock checks
        if (typeCompatibility.isClock(expressionType, argument) || typeCompatibility.isClock(parameterType, argument)) {
            return;
        }
        if (!typeCompatibility.isAssignable(parameterType, expressionType, argument)) {
            acceptError(
                    "Argument of type "
                            + formatType(expressionType)
                            + " is not assignable to parameter '"
                            + parameter.getName()
                            + "' of type "
                            + formatType(parameterType)
                            + ".",
                    argument,
                    OxstsIssueCodes.TYPE_MISMATCH,
                    narrowingCastData(parameterType, expressionType, argument));
        }
    }

    // an unresolved parameter name has no declaration to read it from
    private static String parameterNameAsWritten(Argument argument) {
        if (!argument.getParameter().eIsProxy()) {
            return argument.getParameter().getName();
        }
        return NodeModelUtils.findNodesForFeature(argument, OxstsPackage.Literals.ARGUMENT__PARAMETER).stream()
                .map(NodeModelUtils::getTokenText)
                .findFirst()
                .orElse("");
    }
}
