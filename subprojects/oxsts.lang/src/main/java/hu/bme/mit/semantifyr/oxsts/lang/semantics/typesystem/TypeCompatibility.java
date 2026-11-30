/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.MultiplicityRangeEvaluator;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.SubsetHandler;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArrayLiteral;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DataTypeDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TypeSpecification;
import org.eclipse.emf.ecore.EObject;

public class TypeCompatibility {

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Inject
    private SubsetHandler subsetHandler;

    @Inject
    private MultiplicityRangeEvaluator multiplicityRangeEvaluator;

    public boolean isEnumType(TypeEvaluation typeEvaluation) {
        return typeEvaluation != null && typeEvaluation.getDomain() instanceof EnumDeclaration;
    }

    public boolean isDataType(TypeEvaluation typeEvaluation) {
        return typeEvaluation != null && typeEvaluation.getDomain() instanceof DataTypeDeclaration;
    }

    public boolean isClassType(TypeEvaluation typeEvaluation) {
        return typeEvaluation != null && typeEvaluation.getDomain() instanceof ClassDeclaration;
    }

    public boolean isFeatureType(TypeEvaluation typeEvaluation) {
        return typeEvaluation != null && typeEvaluation.getDomain() instanceof FeatureDeclaration;
    }

    public boolean isAny(TypeEvaluation typeEvaluation, EObject context) {
        return isDomain(typeEvaluation, builtinSymbolResolver.anyDatatype(context));
    }

    public boolean isInt(TypeEvaluation typeEvaluation, EObject context) {
        return isDomain(typeEvaluation, builtinSymbolResolver.intDatatype(context));
    }

    public boolean isBool(TypeEvaluation typeEvaluation, EObject context) {
        return isDomain(typeEvaluation, builtinSymbolResolver.boolDatatype(context));
    }

    public boolean isReal(TypeEvaluation typeEvaluation, EObject context) {
        return isDomain(typeEvaluation, builtinSymbolResolver.realDatatype(context));
    }

    public boolean isString(TypeEvaluation typeEvaluation, EObject context) {
        return isDomain(typeEvaluation, builtinSymbolResolver.stringDatatype(context));
    }

    public boolean isClock(TypeEvaluation typeEvaluation, EObject context) {
        return typeEvaluation != null && isClock(typeEvaluation.getDomain(), context);
    }

    public boolean isClock(DomainDeclaration domain, EObject context) {
        return domain != null && domain == builtinSymbolResolver.clockDatatype(context);
    }

    public boolean isDomain(TypeEvaluation typeEvaluation, DomainDeclaration expected) {
        if (typeEvaluation == null || expected == null) {
            return false;
        }
        return typeEvaluation.getDomain() == expected;
    }

    public boolean isNumeric(TypeEvaluation typeEvaluation, EObject context) {
        if (typeEvaluation instanceof InvalidTypeEvaluation) {
            return true; // don't cascade
        }
        if (isInt(typeEvaluation, context) || isReal(typeEvaluation, context) || isAny(typeEvaluation, context)) {
            return true;
        }

        var unwrapped = unwrappedDomain(typeEvaluation);
        return unwrapped == builtinSymbolResolver.intDatatype(context)
                || unwrapped == builtinSymbolResolver.realDatatype(context)
                || unwrapped == builtinSymbolResolver.anyDatatype(context);
    }

    public boolean isBoolean(TypeEvaluation typeEvaluation, EObject context) {
        if (typeEvaluation instanceof InvalidTypeEvaluation) {
            return true;
        }
        if (isBool(typeEvaluation, context) || isAny(typeEvaluation, context)) {
            return true;
        }

        var unwrapped = unwrappedDomain(typeEvaluation);
        return unwrapped == builtinSymbolResolver.boolDatatype(context)
                || unwrapped == builtinSymbolResolver.anyDatatype(context);
    }

    public DomainDeclaration unwrappedDomain(TypeEvaluation typeEvaluation) {
        if (typeEvaluation == null || typeEvaluation.getDomain() == null) {
            return null;
        }
        var domain = typeEvaluation.getDomain();
        if (domain instanceof FeatureDeclaration feature && feature.getTypeSpecification() != null) {
            return feature.getTypeSpecification().getDomain();
        }
        return domain;
    }

    @SuppressWarnings("BooleanMethodIsAlwaysInverted")
    public boolean isComparable(TypeEvaluation left, TypeEvaluation right, EObject context) {
        if (left instanceof InvalidTypeEvaluation || right instanceof InvalidTypeEvaluation) {
            return true;
        }
        if (left instanceof NothingTypeEvaluation || right instanceof NothingTypeEvaluation) {
            return true;
        }

        var leftDomain = left.getDomain();
        var rightDomain = right.getDomain();
        if (leftDomain instanceof FeatureDeclaration && rightDomain instanceof FeatureDeclaration) {
            // instances of unrelated features are still comparable by identity when their classes are
            leftDomain = unwrap(leftDomain);
            rightDomain = unwrap(rightDomain);
        }
        return isDomainAssignable(leftDomain, rightDomain, context)
                || isDomainAssignable(rightDomain, leftDomain, context);
    }

    public boolean isComparable(TypeEvaluation left, TypeEvaluation right, ComparisonOperator operator) {
        if (!isComparable(left, right, (EObject) operator)) {
            return false;
        }
        var equality = operator.getOp() == ComparisonOp.EQ || operator.getOp() == ComparisonOp.NOT_EQ;
        if ((left.getDomain() instanceof RecordDeclaration || right.getDomain() instanceof RecordDeclaration)
                && (!equality || left instanceof NothingTypeEvaluation || right instanceof NothingTypeEvaluation)) {
            return false;
        }
        var leftArray = isValueArray(left);
        var rightArray = isValueArray(right);
        if ((leftArray || rightArray)
                && (!equality
                        || !leftArray
                        || !rightArray
                        || (!left.getRange().isPerInstance()
                                && !right.getRange().isPerInstance()
                                && left.getRange().getUpperBound()
                                        != right.getRange().getUpperBound()))) {
            return false;
        }
        return equality || (isNumeric(left, operator) && isNumeric(right, operator));
    }

    public boolean isJoinable(TypeEvaluation left, TypeEvaluation right, EObject context) {
        if (!isComparable(left, right, context)) {
            return false;
        }
        if (left instanceof InvalidTypeEvaluation
                || right instanceof InvalidTypeEvaluation
                || left instanceof NothingTypeEvaluation
                || right instanceof NothingTypeEvaluation) {
            return true;
        }
        return isMultiplicityAssignable(left.getRange(), right.getRange())
                || isMultiplicityAssignable(right.getRange(), left.getRange());
    }

    public TypeEvaluation join(TypeEvaluation left, TypeEvaluation right, EObject context) {
        if (left instanceof InvalidTypeEvaluation || right instanceof InvalidTypeEvaluation) {
            return InvalidTypeEvaluation.Instance;
        }
        if (left instanceof NothingTypeEvaluation) {
            return optional(right);
        }
        if (right instanceof NothingTypeEvaluation) {
            return optional(left);
        }
        var range = left.getRange();
        if (range != null && right.getRange() != null) {
            var lowerBound = Math.min(range.getLowerBound(), right.getRange().getLowerBound());
            if (range.isPerInstance() || right.getRange().isPerInstance()) {
                range = RangeEvaluation.perInstance(lowerBound);
            } else {
                range = RangeEvaluation.of(
                        lowerBound,
                        Math.max(range.getUpperBound(), right.getRange().getUpperBound()));
            }
        }
        return new ImmutableTypeEvaluation(joinDomain(left.getDomain(), right.getDomain(), context), range);
    }

    private TypeEvaluation optional(TypeEvaluation type) {
        if (type instanceof NothingTypeEvaluation) {
            return type;
        }
        var range = type.getRange();
        if (range == null) {
            return type;
        }
        if (range.isPerInstance()) {
            return new ImmutableTypeEvaluation(type.getDomain(), RangeEvaluation.perInstance(0));
        }
        return new ImmutableTypeEvaluation(
                type.getDomain(), RangeEvaluation.of(Math.min(0, range.getLowerBound()), range.getUpperBound()));
    }

    private DomainDeclaration joinDomain(DomainDeclaration left, DomainDeclaration right, EObject context) {
        if (isDomainAssignable(left, right, context)) {
            return left;
        }
        if (isDomainAssignable(right, left, context)) {
            return right;
        }
        if (left instanceof FeatureDeclaration && right instanceof FeatureDeclaration) {
            return joinDomain(unwrap(left), unwrap(right), context);
        }
        return left;
    }

    public boolean isAssignable(TypeEvaluation assignee, TypeEvaluation assigned, EObject context) {
        if (assignee instanceof InvalidTypeEvaluation || assigned instanceof InvalidTypeEvaluation) {
            return true;
        }
        // a slot may hold nothing, a whole array never is nothing
        if (assigned instanceof NothingTypeEvaluation) {
            return assignee.getRange() != null
                    && assignee.getRange().getLowerBound() == 0
                    && !isArray(assignee.getRange());
        }
        if (!isDomainAssignable(assignee.getDomain(), assigned.getDomain(), context)) {
            return false;
        }
        return isMultiplicityAssignable(assignee.getRange(), assigned.getRange());
    }

    public boolean isDomainAssignable(DomainDeclaration assignee, DomainDeclaration assigned, EObject context) {
        if (assignee == null || assigned == null) {
            return true;
        }
        if (isAnyDomain(assignee, context)) {
            return true;
        }
        if (assignee == assigned) {
            return true;
        }
        if (assignee instanceof ClassDeclaration assigneeClass && assigned instanceof ClassDeclaration assignedClass) {
            return isSubclassOf(assignedClass, assigneeClass);
        }
        if (assignee instanceof FeatureDeclaration assigneeFeat
                && assigned instanceof FeatureDeclaration assignedFeat) {
            return isFeatureSubsetOf(assignedFeat, assigneeFeat);
        }
        // Mixed class / feature: unwrap one level and retry. A data-typed
        // feature (refers x: int = 3) is interchangeable with its int.
        var assigneeUnwrapped = unwrap(assignee);
        var assignedUnwrapped = unwrap(assigned);
        if (assigneeUnwrapped != assignee || assignedUnwrapped != assigned) {
            return isDomainAssignable(assigneeUnwrapped, assignedUnwrapped, context);
        }
        return false;
    }

    private DomainDeclaration unwrap(DomainDeclaration domain) {
        if (domain instanceof FeatureDeclaration feature && feature.getTypeSpecification() != null) {
            return feature.getTypeSpecification().getDomain();
        }
        return domain;
    }

    private boolean isMultiplicityAssignable(RangeEvaluation assignee, RangeEvaluation assigned) {
        if (assignee == null || assigned == null) {
            return true;
        }
        if (assignee.isPerInstance() || assigned.isPerInstance()) {
            return isPerInstanceAssignable(assignee, assigned);
        }
        var assigneeLowerBound = assignee.getLowerBound();
        var assigneeUpperBound = assignee.getUpperBound();
        var assignedLowerBound = assigned.getLowerBound();
        var assignedUpperBound = assigned.getUpperBound();

        if (assigneeUpperBound != RangeEvaluation.INFINITY
                && assignedUpperBound != RangeEvaluation.INFINITY
                && assignedUpperBound > assigneeUpperBound) {
            return false;
        }

        return assignedLowerBound >= assigneeLowerBound;
    }

    // sizes are compared per instance by the compiler, so here an array only has to meet an array
    private boolean isPerInstanceAssignable(RangeEvaluation assignee, RangeEvaluation assigned) {
        if (!isArray(assignee) || !isArray(assigned)) {
            return false;
        }
        return assignee.getLowerBound() == 0 || assigned.getLowerBound() > 0;
    }

    // the one definition of an array: a bounded number of slots above one
    public static boolean isArray(RangeEvaluation range) {
        return range != null && range.getUpperBound() != RangeEvaluation.INFINITY && range.getUpperBound() > 1;
    }

    public boolean isArray(TypeSpecification typeSpecification) {
        if (typeSpecification.getMultiplicity() == null) {
            return false;
        }
        return isArray(multiplicityRangeEvaluator.evaluateOrNull(typeSpecification));
    }

    // a class- or feature-typed expression denotes instances, which compare by identity, not slot by slot
    public boolean isValueArray(TypeEvaluation type) {
        return isArray(type.getRange())
                && !(type.getDomain() instanceof ClassDeclaration || type.getDomain() instanceof FeatureDeclaration);
    }

    // a one-value literal fills an array whose size comes from a binding
    public TypeEvaluation asArrayOfOne(Expression expression, TypeEvaluation type, TypeEvaluation other) {
        if (expression instanceof ArrayLiteral literal
                && !literal.isRepeatsLast()
                && literal.getValues().size() == 1
                && other != null
                && other.getRange() != null
                && other.getRange().isPerInstance()
                && type.getRange() != null) {
            return new ImmutableTypeEvaluation(
                    type.getDomain(),
                    RangeEvaluation.perInstance(type.getRange().getLowerBound()));
        }
        return type;
    }

    // a slot of an array whose lower bound is 0 admits nothing
    public TypeEvaluation asWrittenSlot(TypeEvaluation slotType, TypeEvaluation arrayType) {
        if (slotType instanceof InvalidTypeEvaluation
                || slotType.getRange() == null
                || arrayType == null
                || arrayType.getRange() == null
                || arrayType.getRange().getLowerBound() != 0) {
            return slotType;
        }
        return new ImmutableTypeEvaluation(slotType.getDomain(), RangeEvaluation.OPTIONAL);
    }

    private boolean isSubclassOf(ClassDeclaration candidate, ClassDeclaration target) {
        if (candidate == target) {
            return true;
        }
        for (var superType : candidate.getSuperTypes()) {
            if (isSubclassOf(superType, target)) {
                return true;
            }
        }
        return false;
    }

    private boolean isFeatureSubsetOf(FeatureDeclaration candidate, FeatureDeclaration target) {
        if (candidate == target) {
            return true;
        }
        var superset = subsetHandler.getSubsetFeature(candidate);
        if (superset == null) {
            return false;
        }
        return isFeatureSubsetOf(superset, target);
    }

    private boolean isAnyDomain(DomainDeclaration domain, EObject context) {
        return domain == builtinSymbolResolver.anyDatatype(context);
    }
}
