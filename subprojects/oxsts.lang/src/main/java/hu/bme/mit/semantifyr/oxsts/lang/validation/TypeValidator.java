/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PropertyTypeHandler;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.InvalidTypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.NothingTypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.TypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AG;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AbstractForOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticBinaryOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArithmeticUnaryOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssumptionOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.BooleanOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CastExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EF;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfThenElse;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IndexingSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineIfOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NegationOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class TypeValidator extends ComposedOxstsValidator {

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Inject
    private PropertyTypeHandler propertyTypeHandler;

    @Check
    public void checkAssignmentTypes(AssignmentOperation assignmentOperation) {
        var target = assignmentOperation.getReference();
        var value = assignmentOperation.getExpression();
        if (target == null || value == null) {
            return;
        }
        var targetType = evaluateTypeSafely(target);
        var valueType = evaluateTypeSafely(value);
        if (targetType == null
                || valueType == null
                || typeCompatibility.isClock(targetType, assignmentOperation)
                || typeCompatibility.isClock(valueType, assignmentOperation)) {
            return;
        }
        valueType = typeCompatibility.asArrayOfOne(value, valueType, targetType);
        if (target instanceof IndexingSuffixExpression indexing) {
            targetType = typeCompatibility.asWrittenSlot(targetType, evaluateTypeSafely(indexing.getPrimary()));
        }
        if (!typeCompatibility.isAssignable(targetType, valueType, assignmentOperation)) {
            acceptError(
                    "Cannot assign value of type "
                            + formatType(valueType)
                            + " to target of type "
                            + formatType(targetType)
                            + ".",
                    assignmentOperation,
                    OxstsIssueCodes.TYPE_MISMATCH,
                    narrowingCastData(targetType, valueType, assignmentOperation));
        }
    }

    @Check
    public void checkAssumptionType(AssumptionOperation assumptionOperation) {
        requireBoolean(assumptionOperation.getExpression(), "`assume` expression must be boolean");
    }

    @Check
    public void checkIfGuardType(IfOperation ifOperation) {
        requireBoolean(ifOperation.getGuard(), "`if` guard must be boolean");
    }

    @Check
    public void checkInlineIfGuardType(InlineIfOperation inlineIfOperation) {
        requireBoolean(inlineIfOperation.getGuard(), "`inline if` guard must be boolean");
    }

    @Check
    public void checkNegationOperandType(NegationOperator negationOperator) {
        requireBoolean(negationOperator.getBody(), "negation operand must be boolean");
    }

    @Check
    public void checkArithmeticUnaryOperandType(ArithmeticUnaryOperator operator) {
        requireNumeric(operator.getBody(), "unary arithmetic operand must be numeric");
    }

    @Check
    public void checkArithmeticBinaryOperandTypes(ArithmeticBinaryOperator operator) {
        requireNumeric(operator.getLeft(), "left arithmetic operand must be numeric");
        requireNumeric(operator.getRight(), "right arithmetic operand must be numeric");
    }

    @Check
    public void checkBooleanOperandTypes(BooleanOperator operator) {
        requireBoolean(operator.getLeft(), "left boolean operand must be boolean");
        requireBoolean(operator.getRight(), "right boolean operand must be boolean");
    }

    @Check
    public void checkComparisonOperandTypes(ComparisonOperator operator) {
        var left = operator.getLeft();
        var right = operator.getRight();
        if (left == null || right == null) {
            return;
        }
        var leftType = evaluateTypeSafely(left);
        var rightType = evaluateTypeSafely(right);
        if (leftType == null || rightType == null) {
            return;
        }
        var leftClock = typeCompatibility.isClock(leftType, operator);
        var rightClock = typeCompatibility.isClock(rightType, operator);
        if (leftClock || rightClock) {
            checkClockComparison(operator, leftType, rightType, leftClock, rightClock);
            return;
        }
        var adjustedLeftType = typeCompatibility.asArrayOfOne(left, leftType, rightType);
        var adjustedRightType = typeCompatibility.asArrayOfOne(right, rightType, adjustedLeftType);
        checkValueComparison(operator, adjustedLeftType, adjustedRightType);
    }

    private void checkClockComparison(
            ComparisonOperator operator,
            TypeEvaluation leftType,
            TypeEvaluation rightType,
            boolean leftClock,
            boolean rightClock) {
        if (leftClock && rightClock) {
            acceptError(
                    "Two clocks cannot be compared; a clock is compared with an integer.",
                    operator,
                    OxstsIssueCodes.INCORRECT_CLOCK_USE);
            return;
        }
        var boundType = leftClock ? rightType : leftType;
        var boundRange = boundType.getRange();
        if ((boundRange != null && (boundRange.getLowerBound() != 1 || boundRange.getUpperBound() != 1))
                || typeCompatibility.unwrappedDomain(boundType) != builtinSymbolResolver.intDatatype(operator)) {
            acceptError(
                    "A clock is compared with an integer, found " + formatType(boundType) + ".",
                    operator,
                    OxstsIssueCodes.INCORRECT_CLOCK_USE);
        }
    }

    private void checkValueComparison(ComparisonOperator operator, TypeEvaluation leftType, TypeEvaluation rightType) {
        var equality = operator.getOp() == ComparisonOp.EQ || operator.getOp() == ComparisonOp.NOT_EQ;
        if (!typeCompatibility.isComparable(leftType, rightType, operator)) {
            acceptError(
                    "Cannot compare values of type " + formatType(leftType) + " and " + formatType(rightType) + ".",
                    operator,
                    OxstsIssueCodes.TYPE_MISMATCH);
        } else if (isInvalidRecordComparison(leftType, rightType, equality)) {
            acceptError(
                    "Records can only be compared with == and != to a record of the same type.",
                    operator,
                    OxstsIssueCodes.TYPE_MISMATCH);
        } else if (isInvalidArrayComparison(leftType, rightType, equality)) {
            acceptError(
                    "Arrays can only be compared with == and != to an array of the same size.",
                    operator,
                    OxstsIssueCodes.TYPE_MISMATCH);
        } else if (!equality
                && (!typeCompatibility.isNumeric(leftType, operator)
                        || !typeCompatibility.isNumeric(rightType, operator))) {
            acceptError(
                    "Ordering comparisons need numeric operands, found "
                            + formatType(leftType)
                            + " and "
                            + formatType(rightType)
                            + "; only == and != compare other values.",
                    operator,
                    OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    private static boolean isInvalidRecordComparison(
            TypeEvaluation leftType, TypeEvaluation rightType, boolean equality) {
        return (leftType.getDomain() instanceof RecordDeclaration || rightType.getDomain() instanceof RecordDeclaration)
                && (leftType instanceof NothingTypeEvaluation || rightType instanceof NothingTypeEvaluation || !equality);
    }

    private boolean isInvalidArrayComparison(TypeEvaluation leftType, TypeEvaluation rightType, boolean equality) {
        var leftArray = typeCompatibility.isValueArray(leftType);
        var rightArray = typeCompatibility.isValueArray(rightType);
        return (leftArray || rightArray)
                && (!leftArray
                        || !rightArray
                        || (!leftType.getRange().isPerInstance()
                                && !rightType.getRange().isPerInstance()
                                && leftType.getRange().getUpperBound()
                                        != rightType.getRange().getUpperBound())
                        || !equality);
    }

    @Check
    public void checkCastCompatibility(CastExpression castExpression) {
        if (castExpression.getBody() == null || castExpression.getTypespecification() == null) {
            return;
        }
        var bodyType = evaluateTypeSafely(castExpression.getBody());
        if (bodyType == null) {
            return;
        }
        var castType = declaredType(castExpression, castExpression.getTypespecification());
        if (castType == null || castType.getDomain() == null) {
            return;
        }
        if (!typeCompatibility.isAssignable(bodyType, castType, castExpression)) {
            acceptError(
                    "Cast from "
                            + formatType(bodyType)
                            + " to "
                            + formatType(castType)
                            + " is not a valid narrowing cast (widening or unrelated types are rejected).",
                    castExpression,
                    OxstsIssueCodes.INVALID_CAST);
        }
    }

    @Check
    public void checkIfThenElseGuardType(IfThenElse expression) {
        requireBoolean(expression.getGuard(), "if-then-else guard must be boolean");
    }

    @Check
    public void checkIfThenElseBranchCompatibility(IfThenElse expression) {
        if (expression.getThen() == null || expression.getElse() == null) {
            return;
        }
        var thenType = evaluateTypeSafely(expression.getThen());
        var elseType = evaluateTypeSafely(expression.getElse());
        if (thenType == null || elseType == null) {
            return;
        }
        if (!typeCompatibility.isJoinable(thenType, elseType, expression)) {
            acceptError(
                    "Branches of if-then-else expression have incompatible types: "
                            + formatType(thenType)
                            + " and "
                            + formatType(elseType)
                            + ".",
                    expression,
                    OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    @Check
    public void checkAGBodyType(AG expression) {
        requireBoolean(expression.getBody(), "`AG` body must be boolean");
    }

    @Check
    public void checkEFBodyType(EF expression) {
        requireBoolean(expression.getBody(), "`EF` body must be boolean");
    }

    @Check
    public void checkForRangeType(AbstractForOperation forOperation) {
        var range = forOperation.getRangeExpression();
        if (range == null) {
            return;
        }
        var type = evaluateTypeSafely(range);
        if (type == null
                || type instanceof InvalidTypeEvaluation
                || typeCompatibility.isFeatureType(type)
                || typeCompatibility.isClassType(type)) {
            return;
        }
        var rangeEvaluation = type.getRange();
        var isCollection = rangeEvaluation != null
                && !(rangeEvaluation.getLowerBound() == 1 && rangeEvaluation.getUpperBound() == 1);
        var isIntegerRange = typeCompatibility.isNumeric(type, forOperation)
                && rangeEvaluation != null
                && rangeEvaluation.getLowerBound() != rangeEvaluation.getUpperBound();
        if (!isCollection && !isIntegerRange) {
            acceptError(
                    "`for` range must be a collection or an integer range (got " + formatType(type) + ").",
                    forOperation,
                    OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    @Check
    public void checkPropertyReturnType(PropertyDeclaration propertyDeclaration) {
        var expression = propertyDeclaration.getExpression();
        if (expression == null) {
            return;
        }
        var returnTypeSpecification = propertyTypeHandler.getPropertyReturnType(propertyDeclaration);
        if (returnTypeSpecification == null) {
            return;
        }
        var expected = declaredType(propertyDeclaration, returnTypeSpecification);
        var actual = evaluateTypeSafely(expression);
        if (actual == null) {
            return;
        }
        if (!typeCompatibility.isAssignable(expected, actual, expression)) {
            acceptError(
                    "Property body has type "
                            + formatType(actual)
                            + " but is expected to return "
                            + formatType(expected)
                            + ".",
                    propertyDeclaration,
                    OxstsPackage.Literals.PROPERTY_DECLARATION__EXPRESSION,
                    0,
                    OxstsIssueCodes.TYPE_MISMATCH,
                    narrowingCastData(expected, actual, expression));
        }
    }

    @Check
    public void checkFeatureBoundExpressionType(FeatureDeclaration featureDeclaration) {
        var expression = featureDeclaration.getExpression();
        if (expression == null || featureDeclaration.getTypeSpecification() == null) {
            return;
        }
        var declared = declaredType(featureDeclaration, featureDeclaration.getTypeSpecification());
        var actual = evaluateTypeSafely(expression);
        if (actual == null) {
            return;
        }
        if (!typeCompatibility.isAssignable(declared, actual, featureDeclaration)) {
            acceptError(
                    "Feature bound expression of type "
                            + formatType(actual)
                            + " is not assignable to '"
                            + featureDeclaration.getName()
                            + "' of type "
                            + formatType(declared)
                            + ".",
                    featureDeclaration,
                    OxstsPackage.Literals.FEATURE_DECLARATION__EXPRESSION,
                    0,
                    OxstsIssueCodes.TYPE_MISMATCH,
                    narrowingCastData(declared, actual, featureDeclaration));
        }
    }
}
