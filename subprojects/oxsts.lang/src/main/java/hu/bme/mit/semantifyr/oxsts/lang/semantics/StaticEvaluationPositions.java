/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Annotation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Argument;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DefiniteMultiplicity;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FieldAssignment;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineForOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.InlineIfOperation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.emf.ecore.EObject;

public class StaticEvaluationPositions {

    public enum Position {
        FEATURE_BINDING(Modality.COMPILE_TIME),
        INLINE_IF_GUARD(Modality.COMPILE_TIME),
        INLINE_FOR_RANGE(Modality.COMPILE_TIME),
        VARIABLE_INITIALIZER(Modality.COMPILE_TIME),
        MULTIPLICITY_BOUND(Modality.COMPILE_TIME),
        ANNOTATION_ARGUMENT(Modality.CONSTANT),
        ;

        private final Modality bound;

        Position(Modality bound) {
            this.bound = bound;
        }

        public Modality bound() {
            return bound;
        }
    }

    // a call's arguments and a record literal's field values belong to the expression around them
    public boolean isOutermost(Expression expression) {
        var container = expression.eContainer();
        return !(container instanceof Expression
                || container instanceof FieldAssignment
                || (container instanceof Argument argument && argument.eContainer() instanceof CallSuffixExpression));
    }

    // null where the compiler evaluates the expression at run time
    public Position positionOf(Expression expression) {
        EObject current = expression;
        while (current instanceof Expression currentExpression && !isOutermost(currentExpression)) {
            current = current.eContainer();
            if (current instanceof FieldAssignment || current instanceof Argument) {
                current = current.eContainer();
            }
        }
        return switch (current.eContainer()) {
            case FeatureDeclaration ignored -> Position.FEATURE_BINDING;
            case InlineIfOperation ignored -> Position.INLINE_IF_GUARD;
            case InlineForOperation ignored -> Position.INLINE_FOR_RANGE;
            case DefiniteMultiplicity ignored -> Position.MULTIPLICITY_BOUND;
            case Argument argument when argument.eContainer() instanceof Annotation -> Position.ANNOTATION_ARGUMENT;
            case VariableDeclaration variable
            when !OxstsUtils.isLocalVariable(variable) && !OxstsUtils.isLoopVariable(variable) ->
                Position.VARIABLE_INITIALIZER;
            case null, default -> null;
        };
    }
}
