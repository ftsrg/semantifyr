/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinAnnotationHandler;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.MultiplicityRangeEvaluator;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.clock.ClockTestAnalysis;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Argument;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticBinaryOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticUnaryOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.HavocOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlinedOxsts;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInteger;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LocalVarDeclarationOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionKind;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class ClockValidator extends ComposedOxstsValidator {

    @Inject
    private ClockTestAnalysis clockTestAnalysis;

    @Inject
    private BuiltinAnnotationHandler builtinAnnotationHandler;

    @Inject
    private MultiplicityRangeEvaluator multiplicityRangeEvaluator;

    @Check
    public void checkClockDeclaration(VariableDeclaration variableDeclaration) {
        if (OxstsUtils.isLoopVariable(variableDeclaration) || !clockTestAnalysis.isClock(variableDeclaration)) {
            return;
        }
        if (variableDeclaration instanceof LocalVarDeclarationOperation) {
            acceptError(
                    "A clock is declared only as a variable of a class, never as a local.",
                    variableDeclaration,
                    OxstsPackage.Literals.VARIABLE_DECLARATION__TYPE_SPECIFICATION,
                    0,
                    OxstsIssueCodes.INCORRECT_CLOCK_USE);
            return;
        }
        if (variableDeclaration.eContainer() instanceof RecordDeclaration) {
            acceptError(
                    "A record field cannot be a clock.",
                    variableDeclaration,
                    OxstsPackage.Literals.VARIABLE_DECLARATION__TYPE_SPECIFICATION,
                    0,
                    OxstsIssueCodes.INCORRECT_CLOCK_USE);
            return;
        }
        var typeSpecification = variableDeclaration.getTypeSpecification();
        if (typeSpecification.getMultiplicity() != null) {
            var range = multiplicityRangeEvaluator.evaluateOrNull(typeSpecification);
            if (range == null) {
                return;
            }
            if (range.getLowerBound() != 1 || range.getUpperBound() != 1) {
                acceptError(
                        "A clock holds exactly one value, so it cannot be an array element or optional.",
                        typeSpecification,
                        OxstsIssueCodes.INCORRECT_CLOCK_USE);
                return;
            }
        }
        var initializer = variableDeclaration.getExpression();
        if (initializer != null && !isLiteralZero(initializer)) {
            acceptError(
                    "A clock starts at 0; its initializer can only be 0.",
                    variableDeclaration,
                    OxstsPackage.Literals.VARIABLE_DECLARATION__EXPRESSION,
                    0,
                    OxstsIssueCodes.INCORRECT_CLOCK_USE);
        }
    }

    @Check
    public void checkClockFeature(FeatureDeclaration featureDeclaration) {
        var typeSpecification = featureDeclaration.getTypeSpecification();
        if (typeSpecification != null && typeCompatibility.isClock(typeSpecification.getDomain(), featureDeclaration)) {
            acceptError(
                    "A clock is declared only as a variable of a class, never as a feature.",
                    featureDeclaration,
                    OxstsPackage.Literals.FEATURE_DECLARATION__TYPE_SPECIFICATION,
                    0,
                    OxstsIssueCodes.INCORRECT_CLOCK_USE);
        }
    }

    @Check
    public void checkClockParameter(ParameterDeclaration parameterDeclaration) {
        var typeSpecification = parameterDeclaration.getTypeSpecification();
        if (typeSpecification != null
                && typeCompatibility.isClock(typeSpecification.getDomain(), parameterDeclaration)) {
            acceptError(
                    "A parameter cannot be a clock.",
                    parameterDeclaration,
                    OxstsPackage.Literals.PARAMETER_DECLARATION__TYPE_SPECIFICATION,
                    0,
                    OxstsIssueCodes.INCORRECT_CLOCK_USE);
        }
    }

    @Check
    public void checkClockReset(AssignmentOperation assignmentOperation) {
        var reference = assignmentOperation.getReference();
        var expression = assignmentOperation.getExpression();
        if (reference == null
                || expression == null
                || clockTestAnalysis.referencedClock(reference) == null
                || isLiteralZero(expression)) {
            return;
        }
        acceptError(
                "A clock is reset only to 0.",
                assignmentOperation,
                OxstsPackage.Literals.ASSIGNMENT_OPERATION__EXPRESSION,
                0,
                OxstsIssueCodes.INCORRECT_CLOCK_USE);
    }

    @Check
    public void checkClockRead(Expression expression) {
        if (!(expression instanceof ElementReference || expression instanceof NavigationSuffixExpression)
                || clockTestAnalysis.referencedClock(expression) == null) {
            return;
        }
        var container = expression.eContainer();
        String message;
        var property = EcoreUtil2.getContainerOfType(expression, PropertyDeclaration.class);
        if (property != null && NamingUtil.isAnonymous(property)) {
            message =
                    "The verified property cannot read a clock; a timing requirement is modelled as a value that a timed branch sets.";
        } else if (property != null && builtinAnnotationHandler.isPropertyTraced(property)) {
            message = "An observed property cannot read a clock; the trace reports every clock's value.";
        } else if (container instanceof AssignmentOperation assignment && assignment.getReference() == expression) {
            return;
        } else if (container instanceof ComparisonOperator) {
            return;
        } else if (container instanceof HavocOperation) {
            message = "A clock cannot be havocked; it is reset to 0 by assignment.";
        } else if (container instanceof Argument) {
            message = "A clock cannot be passed as an argument.";
        } else if (container instanceof ArithmeticBinaryOperator || container instanceof ArithmeticUnaryOperator) {
            message = "Arithmetic on a clock is not allowed; a clock is only compared with an integer.";
        } else {
            message = "A clock is read only in a comparison with an integer.";
        }
        acceptError(message, expression, OxstsIssueCodes.INCORRECT_CLOCK_USE);
    }

    @Check
    public void checkClockTestsClosed(TransitionDeclaration transitionDeclaration) {
        if (transitionDeclaration.getKind() == TransitionKind.INIT) {
            return;
        }
        for (var test : clockTestAnalysis.unclosedTests(transitionDeclaration)) {
            acceptWarning(
                    "This clock test may not be closed; write it as <=, >= or == in a non-negated assume.",
                    test,
                    null,
                    -1,
                    OxstsIssueCodes.CLOCK_TEST_NOT_CLOSED);
        }
    }

    @Check
    public void checkTimeScale(InlinedOxsts inlinedOxsts) {
        if (NodeModelUtils.findNodesForFeature(inlinedOxsts, OxstsPackage.Literals.INLINED_OXSTS__TIME_SCALE)
                .isEmpty()) {
            return;
        }
        if (!inlinedOxsts.isWitness()) {
            acceptError(
                    "Only a witness has a time scale.",
                    inlinedOxsts,
                    OxstsPackage.Literals.INLINED_OXSTS__TIME_SCALE,
                    0,
                    OxstsIssueCodes.INCORRECT_TIME_SCALE);
        } else if (inlinedOxsts.getTimeScale() < 1) {
            acceptError(
                    "A time scale is at least 1.",
                    inlinedOxsts,
                    OxstsPackage.Literals.INLINED_OXSTS__TIME_SCALE,
                    0,
                    OxstsIssueCodes.INCORRECT_TIME_SCALE);
        }
    }

    private static boolean isLiteralZero(Expression expression) {
        return expression instanceof LiteralInteger literal && literal.getValue() == 0;
    }
}
