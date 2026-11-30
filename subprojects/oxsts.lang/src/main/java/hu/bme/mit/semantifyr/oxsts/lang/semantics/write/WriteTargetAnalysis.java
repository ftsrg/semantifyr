/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.write;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.MetaConstantExpressionEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IndexingSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;

public class WriteTargetAnalysis {

    public sealed interface FieldWriteRoot {}

    public record NoFieldWrite() implements FieldWriteRoot {}

    public record ThroughParameter(ParameterDeclaration parameter) implements FieldWriteRoot {}

    public record ThroughValue() implements FieldWriteRoot {}

    public record ThroughVariable() implements FieldWriteRoot {}

    @Inject
    private MetaConstantExpressionEvaluatorProvider metaConstantExpressionEvaluatorProvider;

    // the meta evaluator cannot reduce an indexing, so a written slot is resolved to its array
    public static Expression withoutIndexing(Expression target) {
        var current = target;
        while (current instanceof IndexingSuffixExpression indexing) {
            current = indexing.getPrimary();
        }
        return current;
    }

    // null for a literal or another value that names no declaration
    public NamedElement writtenDeclaration(Expression target) {
        return declarationOf(withoutIndexing(target));
    }

    // null for a slot, a literal or another value that names no declaration
    public NamedElement declarationOf(Expression expression) {
        try {
            return metaConstantExpressionEvaluatorProvider.evaluate(expression);
        } catch (EvaluationFailureException _) {
            return null;
        }
    }

    public FieldWriteRoot fieldWriteRoot(Expression target) {
        var current = target;
        while (current instanceof NavigationSuffixExpression navigation
                && navigation.getMember() instanceof VariableDeclaration member
                && member.eContainer() instanceof RecordDeclaration) {
            current = navigation.getPrimary();
        }
        if (current == target) {
            return new NoFieldWrite();
        }
        if (current instanceof IndexingSuffixExpression indexing) {
            current = indexing.getPrimary();
        }
        if (current instanceof ElementReference reference
                && reference.getElement() instanceof ParameterDeclaration parameter) {
            return new ThroughParameter(parameter);
        }
        if (current instanceof ElementReference || current instanceof NavigationSuffixExpression) {
            return new ThroughVariable();
        }
        return new ThroughValue();
    }
}
