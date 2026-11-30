/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.write.WriteTargetAnalysis;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AssignmentOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.HavocOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineCall;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Operation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EStructuralFeature;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class WriteValidator extends ComposedOxstsValidator {

    @Inject
    private WriteTargetAnalysis writeTargetAnalysis;

    @Check
    public void noAssignmentsToConstants(AssignmentOperation assignmentOperation) {
        if (namesUnresolvedElement(assignmentOperation.getReference())) {
            return;
        }
        var written = writeTargetAnalysis.writtenDeclaration(assignmentOperation.getReference());
        if (written instanceof ParameterDeclaration parameter) {
            rejectParameterWrite(parameter, assignmentOperation, OxstsPackage.Literals.ASSIGNMENT_OPERATION__REFERENCE);
        } else if (!(written instanceof VariableDeclaration)) {
            acceptError(
                    "Only a variable can be assigned.",
                    assignmentOperation,
                    OxstsPackage.Literals.ASSIGNMENT_OPERATION__REFERENCE,
                    0,
                    OxstsIssueCodes.INCORRECT_ASSIGNMENT);
        }
    }

    @Check
    public void checkHavocTargetIsVariable(HavocOperation havocOperation) {
        var reference = havocOperation.getReference();
        if (reference == null || namesUnresolvedElement(reference)) {
            return;
        }
        // a havoc names a whole variable
        var written = writeTargetAnalysis.declarationOf(reference);
        if (written instanceof ParameterDeclaration parameter) {
            rejectParameterWrite(parameter, havocOperation, OxstsPackage.Literals.HAVOC_OPERATION__REFERENCE);
        } else if (!(written instanceof VariableDeclaration)) {
            acceptError(
                    "havoc target must be a variable reference.",
                    havocOperation,
                    OxstsPackage.Literals.HAVOC_OPERATION__REFERENCE,
                    0,
                    OxstsIssueCodes.INCORRECT_ASSIGNMENT);
        }
    }

    // an unresolved name carries its own linking diagnostic
    private static boolean namesUnresolvedElement(Expression target) {
        return switch (WriteTargetAnalysis.withoutIndexing(target)) {
            case ElementReference reference ->
                reference.getElement() == null || reference.getElement().eIsProxy();
            case NavigationSuffixExpression navigation ->
                navigation.getMember() == null || navigation.getMember().eIsProxy();
            case null, default -> false;
        };
    }

    // a runtime argument binds to a local before the body and a compile-time one is substituted, so the write is lost
    private void rejectParameterWrite(ParameterDeclaration parameter, EObject host, EStructuralFeature feature) {
        acceptError(
                "Cannot write parameter '" + parameter.getName() + "': arguments are passed by value.",
                host,
                feature,
                0,
                OxstsIssueCodes.INCORRECT_ASSIGNMENT);
    }

    @Check
    public void checkAssignmentTargetIsRuntime(AssignmentOperation assignmentOperation) {
        checkWriteTargetIsRuntime(
                assignmentOperation.getReference(),
                assignmentOperation,
                OxstsPackage.Literals.ASSIGNMENT_OPERATION__REFERENCE);
    }

    @Check
    public void checkHavocTargetIsRuntime(HavocOperation havocOperation) {
        checkWriteTargetIsRuntime(
                havocOperation.getReference(), havocOperation, OxstsPackage.Literals.HAVOC_OPERATION__REFERENCE);
    }

    // The right-hand side is at most RUNTIME, so it always fits a runtime target.
    private void checkWriteTargetIsRuntime(Expression target, EObject host, EStructuralFeature feature) {
        if (target == null) {
            return;
        }
        var written = writeTargetAnalysis.writtenDeclaration(target);
        var modality = evaluateModalitySafely(target);
        if (written instanceof VariableDeclaration variable
                && modality != null
                && modality != Modality.RUNTIME
                && !OxstsUtils.isLoopVariable(variable)) {
            acceptError(
                    "Cannot write '"
                            + variable.getName()
                            + "': it has modality "
                            + modality
                            + " and is substituted at compile time, only runtime variables can be written.",
                    host,
                    feature,
                    0,
                    OxstsIssueCodes.INCORRECT_ASSIGNMENT);
        }
    }

    @Check
    public void checkNoFieldWriteThroughParameter(AssignmentOperation assignmentOperation) {
        rejectFieldWriteThroughValue(
                assignmentOperation.getReference(),
                assignmentOperation,
                OxstsPackage.Literals.ASSIGNMENT_OPERATION__REFERENCE);
    }

    @Check
    public void checkNoFieldHavocThroughParameter(HavocOperation havocOperation) {
        rejectFieldWriteThroughValue(
                havocOperation.getReference(), havocOperation, OxstsPackage.Literals.HAVOC_OPERATION__REFERENCE);
    }

    private void rejectFieldWriteThroughValue(Expression target, EObject host, EStructuralFeature feature) {
        switch (writeTargetAnalysis.fieldWriteRoot(target)) {
            case WriteTargetAnalysis.ThroughParameter(var parameter) ->
                acceptError(
                        "Cannot write a field of parameter '"
                                + parameter.getName()
                                + "': parameters are passed by value.",
                        host,
                        feature,
                        0,
                        OxstsIssueCodes.INCORRECT_ASSIGNMENT);
            case WriteTargetAnalysis.ThroughValue ignored ->
                acceptError(
                        "Cannot write a field of a record value, only a field of a record variable.",
                        host,
                        feature,
                        0,
                        OxstsIssueCodes.INCORRECT_ASSIGNMENT);
            case WriteTargetAnalysis.ThroughVariable ignored -> {}
            case WriteTargetAnalysis.NoFieldWrite ignored -> {}
        }
    }

    @Check
    public void checkNoLoopVariableWrite(Operation operation) {
        Expression target;
        EStructuralFeature feature;
        if (operation instanceof AssignmentOperation assignmentOperation) {
            target = assignmentOperation.getReference();
            feature = OxstsPackage.Literals.ASSIGNMENT_OPERATION__REFERENCE;
        } else if (operation instanceof HavocOperation havocOperation) {
            target = havocOperation.getReference();
            feature = OxstsPackage.Literals.HAVOC_OPERATION__REFERENCE;
        } else {
            return;
        }
        if (target != null
                && writeTargetAnalysis.writtenDeclaration(target) instanceof VariableDeclaration variable
                && OxstsUtils.isLoopVariable(variable)) {
            acceptError(
                    "Cannot write loop variable '" + variable.getName() + "': it takes its values from the range.",
                    operation,
                    feature,
                    0,
                    OxstsIssueCodes.INCORRECT_ASSIGNMENT);
        }
    }

    @Check
    public void checkNoWriteOrOptionalNavigationThroughRuntimeHolder(NavigationSuffixExpression expression) {
        // the unresolved member carries its own linking diagnostic
        if (expression.getMember() == null || expression.getMember().eIsProxy()) {
            return;
        }
        if (expression.eContainer() instanceof CallSuffixExpression call
                && call.getPrimary() == expression
                && (!expression.isOptional() || call.eContainer() instanceof InlineCall)) {
            return;
        }
        if (expression.getMember() instanceof VariableDeclaration member
                && member.eContainer() instanceof RecordDeclaration) {
            return;
        }
        var holder = writeTargetAnalysis.writtenDeclaration(expression.getPrimary());
        var holderKind = switch (holder) {
            case VariableDeclaration ignored -> "variable";
            case ParameterDeclaration ignored -> "parameter";
            case null, default -> null;
        };
        if (holderKind == null || evaluateModalitySafely(expression.getPrimary()) != Modality.RUNTIME) {
            return;
        }
        if (OxstsUtils.isPrimaryOfWrittenExpression(expression.getPrimary())) {
            acceptError(
                    "Writing through "
                            + holderKind
                            + " '"
                            + holder.getName()
                            + "' is not yet supported by the compiler; only a read or a call through a "
                            + holderKind
                            + " dispatches over the instances it may hold.",
                    expression,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        } else if (expression.isOptional()) {
            acceptError(
                    "Optional navigation '?.' through "
                            + holderKind
                            + " '"
                            + holder.getName()
                            + "' is not yet supported by the compiler; a read or a property call with '.' dispatches over the instances the "
                            + holderKind
                            + " may hold.",
                    expression,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
    }
}
