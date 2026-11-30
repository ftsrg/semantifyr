/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.MultiplicityRangeEvaluator;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.StaticEvaluationPositions;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DataTypeDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FieldAssignment;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordLiteral;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TypeSpecification;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import java.util.LinkedHashSet;
import java.util.Set;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class RecordValidator extends ComposedOxstsValidator {

    @Inject
    private MultiplicityRangeEvaluator multiplicityRangeEvaluator;

    @Inject
    private StaticEvaluationPositions staticEvaluationPositions;

    @Check
    public void checkRecordNotRecursive(RecordDeclaration recordDeclaration) {
        if (containsRecord(recordDeclaration, recordDeclaration, new LinkedHashSet<>())) {
            acceptError(
                    "Record '" + recordDeclaration.getName() + "' contains itself, so it has no finite value.",
                    recordDeclaration,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.RECURSIVE_RECORD);
        }
    }

    private static boolean containsRecord(
            RecordDeclaration holder, RecordDeclaration target, Set<RecordDeclaration> visited) {
        if (!visited.add(holder)) {
            return false;
        }
        for (var member : holder.getMembers()) {
            if (member instanceof VariableDeclaration field
                    && field.getTypeSpecification() != null
                    && field.getTypeSpecification().getDomain() instanceof RecordDeclaration fieldRecord
                    && (fieldRecord == target || containsRecord(fieldRecord, target, visited))) {
                return true;
            }
        }
        return false;
    }

    @Check
    public void checkRecordFieldSupported(VariableDeclaration variableDeclaration) {
        var typeSpecification = variableDeclaration.getTypeSpecification();
        if (!(variableDeclaration.eContainer() instanceof RecordDeclaration) || typeSpecification == null) {
            return;
        }
        var domain = typeSpecification.getDomain();
        if (!(domain instanceof DataTypeDeclaration
                || domain instanceof EnumDeclaration
                || domain instanceof RecordDeclaration)) {
            acceptError(
                    "Record fields must have a data, enum or record type; '"
                            + variableDeclaration.getName()
                            + "' has type '"
                            + NamingUtil.getName(domain)
                            + "'.",
                    variableDeclaration,
                    OxstsPackage.Literals.VARIABLE_DECLARATION__TYPE_SPECIFICATION,
                    0,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        } else if (!(domain instanceof RecordDeclaration) && typeCompatibility.isArray(typeSpecification)) {
            acceptError(
                    "Array fields in records are not yet supported by the compiler; '"
                            + variableDeclaration.getName()
                            + "' is an array.",
                    variableDeclaration,
                    OxstsPackage.Literals.VARIABLE_DECLARATION__TYPE_SPECIFICATION,
                    0,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
    }

    @Check
    public void checkRecordMultiplicity(TypeSpecification typeSpecification) {
        if (!(typeSpecification.getDomain() instanceof RecordDeclaration record)
                || typeSpecification.getMultiplicity() == null) {
            return;
        }
        RangeEvaluation range;
        try {
            range = multiplicityRangeEvaluator.evaluate(typeSpecification);
        } catch (EvaluationFailureException | IllegalArgumentException _) {
            // a size that does not evaluate carries its own diagnostic
            return;
        }
        if (range.getLowerBound() == 1 && range.getUpperBound() == 1) {
            return;
        }
        if (!typeCompatibility.isArray(typeSpecification)) {
            acceptError(
                    "A value of record type '" + record.getName() + "' must hold exactly one record.",
                    typeSpecification,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        } else if (!OxstsUtils.isClassLevelVariable(typeSpecification.eContainer())) {
            acceptError(
                    "Arrays of records are not yet supported by the compiler outside a class-level variable.",
                    typeSpecification,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        } else if (range.getLowerBound() == 0) {
            acceptError(
                    "A slot of an array of records holds a record, never nothing; the lower bound cannot be 0.",
                    typeSpecification,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
    }

    @Check
    public void checkRecordLiteralFields(RecordLiteral recordLiteral) {
        var record = recordLiteral.getRecord();
        if (record == null || record.eIsProxy()) {
            return;
        }
        var assigned = new LinkedHashSet<VariableDeclaration>();
        for (var fieldAssignment : recordLiteral.getFields()) {
            var field = fieldAssignment.getField();
            if (field != null && !field.eIsProxy() && !assigned.add(field)) {
                acceptError(
                        "Field '" + field.getName() + "' is assigned more than once.",
                        fieldAssignment,
                        OxstsPackage.Literals.FIELD_ASSIGNMENT__FIELD,
                        0,
                        OxstsIssueCodes.DUPLICATE_NAME_ISSUE);
            }
        }
    }

    @Check
    public void checkFieldAssignmentType(FieldAssignment fieldAssignment) {
        var field = fieldAssignment.getField();
        var expression = fieldAssignment.getExpression();
        if (field == null || field.eIsProxy() || field.getTypeSpecification() == null || expression == null) {
            return;
        }
        var declared = declaredType(field, field.getTypeSpecification());
        var actual = evaluateTypeSafely(expression);
        if (actual == null) {
            return;
        }
        if (!typeCompatibility.isAssignable(declared, actual, fieldAssignment)) {
            acceptError(
                    "Value of type "
                            + formatType(actual)
                            + " is not assignable to field '"
                            + field.getName()
                            + "' of type "
                            + formatType(declared)
                            + ".",
                    fieldAssignment,
                    OxstsPackage.Literals.FIELD_ASSIGNMENT__EXPRESSION,
                    0,
                    OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    @Check
    public void checkRecordLiteralNotEvaluatedAtCompileTime(RecordLiteral recordLiteral) {
        var position = staticEvaluationPositions.positionOf(recordLiteral);
        if (position == null) {
            return;
        }
        var positionText = switch (position) {
            case INLINE_IF_GUARD -> "an `inline if` guard";
            case INLINE_FOR_RANGE -> "an `inline for` range";
            case FEATURE_BINDING -> "a feature binding";
            case MULTIPLICITY_BOUND -> "a multiplicity";
            case ANNOTATION_ARGUMENT -> "an annotation argument";
            // the compiler evaluates a variable's initializer through the record's fields
            case VARIABLE_INITIALIZER -> null;
        };
        if (positionText != null) {
            acceptError(
                    "Record literals are not yet evaluated at compile time, so one cannot appear in "
                            + positionText
                            + ".",
                    recordLiteral,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
    }

    // `p := Point {}` parses as `p := Point` followed by an empty sequence
    @Check
    public void checkRecordNameNotUsedAsValue(ElementReference reference) {
        if (reference.getElement() instanceof RecordDeclaration record
                && !record.eIsProxy()
                && !(reference.eContainer() instanceof CallSuffixExpression call && call.getPrimary() == reference)) {
            acceptError(
                    "'"
                            + record.getName()
                            + "' is a record type, not a value; write a literal that names at least one field, such as '"
                            + record.getName()
                            + " { ... }'.",
                    reference,
                    OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    @Check
    public void checkFeatureNotRecordTyped(FeatureDeclaration featureDeclaration) {
        var typeSpecification = featureDeclaration.getTypeSpecification();
        if (typeSpecification != null && typeSpecification.getDomain() instanceof RecordDeclaration) {
            acceptError(
                    "Record-typed features are not yet supported by the compiler; declare '"
                            + featureDeclaration.getName()
                            + "' as a variable.",
                    featureDeclaration,
                    OxstsPackage.Literals.FEATURE_DECLARATION__TYPE_SPECIFICATION,
                    0,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
    }
}
