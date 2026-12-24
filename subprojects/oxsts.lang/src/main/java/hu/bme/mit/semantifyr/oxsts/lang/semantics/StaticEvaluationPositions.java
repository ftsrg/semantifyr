/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.call.ArgumentBinder;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.call.CallAnalysis;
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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParametricDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.emf.ecore.EObject;

public class StaticEvaluationPositions {

    public enum Position {
        FEATURE_BINDING(Modality.COMPILE_TIME),
        INLINE_IF_GUARD(Modality.COMPILE_TIME),
        INLINE_FOR_RANGE(Modality.COMPILE_TIME),
        VARIABLE_INITIALIZER(Modality.COMPILE_TIME),
        MULTIPLICITY_BOUND(Modality.COMPILE_TIME),
        STATIC_ARGUMENT(Modality.COMPILE_TIME),
        PATTERN_ARGUMENT(Modality.COMPILE_TIME),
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

    @Inject
    private CallAnalysis callAnalysis;

    @Inject
    private ArgumentBinder argumentBinder;

    // a call's run-time arguments and a record literal's field values belong to the expression around them
    public boolean isOutermost(Expression expression) {
        var container = expression.eContainer();
        return !(container instanceof Expression
                || container instanceof FieldAssignment
                || (container instanceof Argument argument
                        && argument.eContainer() instanceof CallSuffixExpression
                        && staticParameterOf(argument) == null
                        && !isPatternArgument(argument)));
    }

    public Position positionOf(Expression expression) {
        EObject current = expression;
        while (current instanceof Expression currentExpression && !isOutermost(currentExpression)) {
            current = current.eContainer();
            if (current instanceof FieldAssignment || current instanceof Argument) {
                current = current.eContainer();
            }
        }
        return switch (current.eContainer()) {
            case FeatureDeclaration _ -> Position.FEATURE_BINDING;
            case InlineIfOperation _ -> Position.INLINE_IF_GUARD;
            case InlineForOperation _ -> Position.INLINE_FOR_RANGE;
            case DefiniteMultiplicity _ -> Position.MULTIPLICITY_BOUND;
            case Argument argument when argument.eContainer() instanceof Annotation -> Position.ANNOTATION_ARGUMENT;
            case Argument argument when staticParameterOf(argument) != null -> Position.STATIC_ARGUMENT;
            case Argument argument when isPatternArgument(argument) -> Position.PATTERN_ARGUMENT;
            case VariableDeclaration variable
            when !OxstsUtils.isLocalVariable(variable) && !OxstsUtils.isLoopVariable(variable) ->
                Position.VARIABLE_INITIALIZER;
            case null, default -> null;
        };
    }

    private boolean isPatternArgument(Argument argument) {
        return argument.eContainer() instanceof CallSuffixExpression call
                && callAnalysis.calledDeclaration(call) instanceof PatternDeclaration;
    }

    public ParameterDeclaration staticParameterOf(Argument argument) {
        if (!(argument.eContainer() instanceof CallSuffixExpression call)
                || !(callAnalysis.calledDeclaration(call) instanceof ParametricDeclaration called)) {
            return null;
        }
        var parameters = called.getParameters();
        var boundArguments =
                argumentBinder.bind(call.getArguments(), parameters).boundArguments();
        for (int i = 0; i < parameters.size(); i++) {
            if (boundArguments.get(i) == argument && parameters.get(i).isStatic()) {
                return parameters.get(i);
            }
        }
        return null;
    }
}
