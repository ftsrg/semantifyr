/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.call.CallAnalysis;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineCall;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParametricDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TypeSpecification;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class CallValidator extends ArgumentListValidator {

    @Inject
    private CallAnalysis callAnalysis;

    @Inject
    private BuiltinAnnotationHandler builtinAnnotationHandler;

    @Check
    public void checkValidCalledElements(CallSuffixExpression callSuffixExpression) {
        var called = callAnalysis.calledDeclaration(callSuffixExpression);
        if (called != null && !OxstsUtils.isCallable(called)) {
            acceptError(
                    "'" + called.getName() + "' is not a transition or a property, so it cannot be called.",
                    callSuffixExpression,
                    OxstsPackage.Literals.POSTFIX_UNARY_EXPRESSION__PRIMARY,
                    0,
                    OxstsIssueCodes.INCORRECT_CALLED_ELEMENT);
        }
    }

    // a transition has no value, so the inliner runs it only as an inline call
    @Check
    public void checkTransitionCalledInline(CallSuffixExpression callSuffixExpression) {
        if (callAnalysis.calledDeclaration(callSuffixExpression) instanceof TransitionDeclaration transition
                && !(callSuffixExpression.eContainer() instanceof InlineCall inlineCall
                        && inlineCall.getCallExpression() == callSuffixExpression)) {
            acceptError(
                    "'"
                            + NamingUtil.getName(transition)
                            + "' is a transition, which has no value; it is called only by an inline call.",
                    callSuffixExpression,
                    OxstsPackage.Literals.POSTFIX_UNARY_EXPRESSION__PRIMARY,
                    0,
                    OxstsIssueCodes.INCORRECT_CALLED_ELEMENT);
        }
    }

    @Check
    public void checkCallExpressionArgumentCount(CallSuffixExpression callSuffixExpression) {
        if (callAnalysis.calledDeclaration(callSuffixExpression) instanceof ParametricDeclaration called) {
            var arguments = callSuffixExpression.getArguments();
            var parameters = called.getParameters();
            checkArgumentCount(
                    argumentBinder.bind(arguments, parameters),
                    arguments.size(),
                    parameters.size(),
                    callSuffixExpression);
        }
    }

    @Check
    public void checkCallArgumentBindings(CallSuffixExpression callSuffixExpression) {
        if (callAnalysis.calledDeclaration(callSuffixExpression) instanceof ParametricDeclaration called) {
            checkArgumentBindings(argumentBinder.bind(callSuffixExpression.getArguments(), called.getParameters()));
        }
    }

    @Check
    public void checkCallExpressionArgumentTypes(CallSuffixExpression callSuffixExpression) {
        if (callAnalysis.calledDeclaration(callSuffixExpression) instanceof ParametricDeclaration called) {
            var parameters = called.getParameters();
            checkArgumentTypes(argumentBinder.bind(callSuffixExpression.getArguments(), parameters), parameters);
        }
    }

    @Check
    public void checkStaticArgumentModality(CallSuffixExpression callSuffixExpression) {
        if (!(callAnalysis.calledDeclaration(callSuffixExpression) instanceof ParametricDeclaration called)) {
            return;
        }
        var parameters = called.getParameters();
        var binding = argumentBinder.bind(callSuffixExpression.getArguments(), parameters);
        for (int i = 0; i < parameters.size(); i++) {
            var parameter = parameters.get(i);
            var argument = binding.boundArguments().get(i);
            if (!parameter.isStatic() || argument == null || argument.getExpression() == null) {
                continue;
            }
            var modality = evaluateModalitySafely(argument.getExpression());
            if (modality != null && !modality.isAtMost(Modality.COMPILE_TIME)) {
                acceptError(
                        "The argument of static parameter '"
                                + parameter.getName()
                                + "' must be evaluable at compile time (got modality "
                                + modality
                                + ").",
                        argument,
                        OxstsIssueCodes.EXPRESSION_MODALITY_TOO_HIGH);
            }
        }
    }

    @Check
    public void checkParameterOrder(ParametricDeclaration parametricDeclaration) {
        ParameterDeclaration firstOptional = null;
        for (var parameter : parametricDeclaration.getParameters()) {
            if (argumentBinder.isOptional(parameter)) {
                if (firstOptional == null) {
                    firstOptional = parameter;
                }
            } else if (firstOptional != null) {
                var optionalName = firstOptional.getName() != null ? firstOptional.getName() : "<unnamed>";
                var parameterName = parameter.getName() != null ? parameter.getName() : "<unnamed>";
                acceptError(
                        "Required parameter '"
                                + parameterName
                                + "' cannot follow optional parameter '"
                                + optionalName
                                + "'. Declare required parameters before optional ones.",
                        parameter,
                        OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                        0,
                        OxstsIssueCodes.INVALID_CALL_ARGUMENTS_COUNT);
            }
        }
    }

    @Check
    public void checkTracedCallArgumentType(CallSuffixExpression callSuffixExpression) {
        if (!(callAnalysis.calledDeclaration(callSuffixExpression) instanceof TransitionDeclaration transition)
                || !builtinAnnotationHandler.isTransitionTraced(transition)) {
            return;
        }
        for (var argument : callSuffixExpression.getArguments()) {
            var argumentType = argument.getExpression() != null ? evaluateTypeSafely(argument.getExpression()) : null;
            if (argumentType != null && argumentType.getDomain() instanceof RecordDeclaration) {
                acceptError(
                        "Record arguments of the traced transition '"
                                + NamingUtil.getName(transition)
                                + "' are not yet supported by the compiler, the witness cannot record a record value.",
                        argument,
                        OxstsIssueCodes.UNSUPPORTED_FEATURE);
            }
        }
    }

    @Check
    public void checkCallThroughSingleValuedFeature(CallSuffixExpression callSuffixExpression) {
        var holder = callAnalysis.holder(callSuffixExpression);
        if (holder == null || !(holder.member() instanceof FeatureDeclaration feature) || !holder.isManyValued()) {
            return;
        }
        var upperBound = holder.range().getUpperBound();
        var upperText = upperBound == RangeEvaluation.INFINITY ? "*" : String.valueOf(upperBound);
        acceptError(
                "Cannot call through feature '"
                        + feature.getName()
                        + "', whose upper multiplicity is "
                        + upperText
                        + "; a call needs a holder with at most one instance, so call each instance in an `inline for` over the feature.",
                holder.navigation(),
                OxstsIssueCodes.CALL_THROUGH_MANY_VALUED_FEATURE);
    }

    @Check
    public void checkInlineCallHolderMultiplicity(CallSuffixExpression callSuffixExpression) {
        if (!(callSuffixExpression.eContainer() instanceof InlineCall inlineCall)
                || inlineCall.getCallExpression() != callSuffixExpression) {
            return;
        }
        var holder = callAnalysis.holder(callSuffixExpression);
        if (holder == null
                || holder.navigation().getMember() == null
                || holder.navigation().getMember().eIsProxy()) {
            return;
        }
        // checkCallThroughSingleValuedFeature reports it
        if (holder.member() instanceof FeatureDeclaration && holder.isManyValued()) {
            return;
        }
        var navigation = holder.navigation();
        var range = holder.range();
        var upperBound = range.getUpperBound();
        var expected = navigation.isOptional() ? RangeEvaluation.OPTIONAL : RangeEvaluation.ONE;
        if (range.getLowerBound() == expected.getLowerBound() && upperBound == expected.getUpperBound()) {
            return;
        }
        var operator = navigation.isOptional() ? "?." : ".";
        var expectedText = navigation.isOptional() ? "[0..1]" : "[1]";
        var hint = range.getLowerBound() == 0 && upperBound == 1
                ? "; call with '?.', which drops the call when the holder is absent"
                : range.getLowerBound() == 1 && upperBound == 1 ? "; call with '.'" : "";
        acceptError(
                "An inline call with '"
                        + operator
                        + "' needs a holder of multiplicity "
                        + expectedText
                        + ", and '"
                        + NamingUtil.getName(holder.member())
                        + "' is "
                        + multiplicityText(holder.typeSpecification(), range)
                        + hint
                        + ".",
                navigation,
                OxstsIssueCodes.INCORRECT_CALL_HOLDER_MULTIPLICITY);
    }

    private static String multiplicityText(TypeSpecification typeSpecification, RangeEvaluation range) {
        var multiplicity = typeSpecification.getMultiplicity();
        if (multiplicity == null) {
            return "[1]";
        }
        var node = NodeModelUtils.findActualNodeFor(multiplicity);
        if (node == null) {
            return "[" + range.getLowerBound() + ".." + range.getUpperBound() + "]";
        }
        return NodeModelUtils.getTokenText(node);
    }
}
