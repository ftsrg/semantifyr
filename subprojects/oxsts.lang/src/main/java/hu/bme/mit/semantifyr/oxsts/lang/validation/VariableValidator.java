/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.MultiplicityRangeEvaluator;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ImmutableTypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArrayLiteral;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DefiniteMultiplicity;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInfinity;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralNothing;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.UnboundedMultiplicity;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class VariableValidator extends ComposedOxstsValidator {

    @Inject
    private MultiplicityRangeEvaluator multiplicityRangeEvaluator;

    @Check
    public void checkVariableInitialized(VariableDeclaration variableDeclaration) {
        // a nameless variable is half-parsed, and its syntax error is the diagnostic
        if (OxstsUtils.isLoopVariable(variableDeclaration) || variableDeclaration.getName() == null) {
            return;
        }
        var initializer = variableDeclaration.getExpression();
        if (initializer == null) {
            acceptError(
                    "Variable '"
                            + variableDeclaration.getName()
                            + "' has no initializer; an arbitrary initial value is a havoc in init.",
                    variableDeclaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.MISSING_INITIALIZER);
            return;
        }
        var typeSpecification = variableDeclaration.getTypeSpecification();
        if (!(initializer instanceof ArrayLiteral arrayLiteral)
                || typeSpecification == null
                || !typeCompatibility.isArray(typeSpecification)) {
            return;
        }
        var range = multiplicityRangeEvaluator.evaluate(typeSpecification);
        if (range.isPerInstance()) {
            if (range.getLowerBound() > 0
                    && arrayLiteral.getValues().stream().anyMatch(LiteralNothing.class::isInstance)) {
                acceptError(
                        "A slot of '"
                                + variableDeclaration.getName()
                                + "' holds a value, never nothing; a lower bound of 0 admits nothing in a slot.",
                        arrayLiteral,
                        OxstsIssueCodes.TYPE_MISMATCH);
            }
            return;
        }
        var valueCount = arrayLiteral.getValues().size();
        if (arrayLiteral.isRepeatsLast()) {
            if (valueCount > range.getUpperBound()) {
                acceptError(
                        "Array literal gives "
                                + valueCount
                                + " values for the "
                                + range.getUpperBound()
                                + " slots of '"
                                + variableDeclaration.getName()
                                + "'.",
                        arrayLiteral,
                        OxstsIssueCodes.TYPE_MISMATCH);
            }
            return;
        }
        // a literal outside the multiplicity is already a type mismatch
        if (valueCount >= range.getLowerBound() && valueCount < range.getUpperBound()) {
            acceptError(
                    "Array literal gives "
                            + valueCount
                            + " of the "
                            + range.getUpperBound()
                            + " slots of '"
                            + variableDeclaration.getName()
                            + "'.",
                    arrayLiteral,
                    OxstsIssueCodes.MISSING_INITIALIZER);
        }
    }

    // FIXME: this should be removed along with solving the problem in
    // semantics#OxstsInflator#pullDownVariables()
    @Check
    public void checkNoImplicitlyTypeVariables(VariableDeclaration variableDeclaration) {
        // a nameless variable is half-parsed, and its syntax error is the diagnostic
        if (OxstsUtils.isLoopVariable(variableDeclaration) || variableDeclaration.getName() == null) {
            return;
        }
        if (variableDeclaration.getTypeSpecification() == null) {
            acceptError(
                    "Variable '" + variableDeclaration.getName() + "' needs a declared type.",
                    variableDeclaration,
                    OxstsIssueCodes.VARIABLE_WITH_IMPLICIT_TYPE);
        }
    }

    @Check
    public void checkVariableInitializerType(VariableDeclaration variableDeclaration) {
        if (OxstsUtils.isLoopVariable(variableDeclaration)) {
            return;
        }
        var initializer = variableDeclaration.getExpression();
        if (initializer == null || variableDeclaration.getTypeSpecification() == null) {
            return;
        }
        var declared = declaredType(variableDeclaration, variableDeclaration.getTypeSpecification());
        var actual = evaluateTypeSafely(initializer);
        if (actual == null || typeCompatibility.isClock(declared, variableDeclaration)) {
            return;
        }
        if (initializer instanceof ArrayLiteral literal && literal.isRepeatsLast()) {
            actual = new ImmutableTypeEvaluation(actual.getDomain(), declared.getRange());
        }
        actual = typeCompatibility.asArrayOfOne(initializer, actual, declared);
        if (!typeCompatibility.isAssignable(declared, actual, variableDeclaration)) {
            acceptError(
                    "Initializer of type "
                            + formatType(actual)
                            + " is not assignable to variable '"
                            + variableDeclaration.getName()
                            + "' of type "
                            + formatType(declared)
                            + ".",
                    variableDeclaration,
                    OxstsPackage.Literals.VARIABLE_DECLARATION__EXPRESSION,
                    0,
                    OxstsIssueCodes.TYPE_MISMATCH,
                    narrowingCastData(declared, actual, variableDeclaration));
        }
    }

    @Check
    public void checkVariableMultiplicityBounded(VariableDeclaration variableDeclaration) {
        if (OxstsUtils.isLoopVariable(variableDeclaration) || variableDeclaration.getTypeSpecification() == null) {
            return;
        }
        var multiplicity = variableDeclaration.getTypeSpecification().getMultiplicity();
        if (multiplicity instanceof UnboundedMultiplicity) {
            acceptError(
                    "Array size must have a compile-time upper bound (got unbounded multiplicity `[]`).",
                    variableDeclaration,
                    OxstsIssueCodes.TYPE_MISMATCH);
        } else if (multiplicity instanceof DefiniteMultiplicity definite
                && definite.getExpression() != null
                && containsInfinity(definite.getExpression())) {
            acceptError(
                    "Array size must have a compile-time upper bound (got `*` / infinity in multiplicity).",
                    variableDeclaration,
                    OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    @Check
    public void checkLocalArraySizeConstant(VariableDeclaration variableDeclaration) {
        var typeSpecification = variableDeclaration.getTypeSpecification();
        if (typeSpecification == null
                || typeSpecification.getMultiplicity() == null
                || OxstsUtils.isClassLevelVariable(variableDeclaration)
                || variableDeclaration.eContainer() instanceof RecordDeclaration) {
            return;
        }
        RangeEvaluation range;
        try {
            range = multiplicityRangeEvaluator.evaluate(typeSpecification);
        } catch (EvaluationFailureException | IllegalArgumentException _) {
            // a size that does not evaluate carries its own diagnostic
            return;
        }
        if (range.isPerInstance()) {
            acceptError(
                    "The size of local array '"
                            + variableDeclaration.getName()
                            + "' must be a constant; only a class-level variable takes its size from a binding.",
                    variableDeclaration,
                    OxstsPackage.Literals.VARIABLE_DECLARATION__TYPE_SPECIFICATION,
                    0,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
    }

    private static boolean containsInfinity(EObject expression) {
        return expression instanceof LiteralInfinity
                || EcoreUtil2.eAllContentsAsList(expression).stream().anyMatch(LiteralInfinity.class::isInstance);
    }
}
