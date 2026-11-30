/*
 * SPDX-FileCopyrightText: 2023-2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.InvalidTypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ArrayLiteral;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DefiniteMultiplicity;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IndexingSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInfinity;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RangeExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class ArrayValidator extends ComposedOxstsValidator {

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Check
    public void checkMultiplicityNotBareInfinity(DefiniteMultiplicity definiteMultiplicity) {
        if (definiteMultiplicity.getExpression() instanceof LiteralInfinity) {
            acceptError(
                    "`[*]` is not a valid multiplicity. Use `[]` for unbounded or `[lb..*]` for a lower-bounded unbounded range.",
                    definiteMultiplicity,
                    OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    @Check
    public void checkMultiplicityBoundType(DefiniteMultiplicity definiteMultiplicity) {
        var expression = definiteMultiplicity.getExpression();
        if (expression instanceof RangeExpression range) {
            checkMultiplicityBoundIsInteger(range.getLeft());
            checkMultiplicityBoundIsInteger(range.getRight());
        } else {
            checkMultiplicityBoundIsInteger(expression);
        }
    }

    private void checkMultiplicityBoundIsInteger(Expression bound) {
        if (bound == null || bound instanceof LiteralInfinity) {
            return;
        }
        var type = evaluateTypeSafely(bound);
        if (type == null || type instanceof InvalidTypeEvaluation) {
            return;
        }
        if (typeCompatibility.unwrappedDomain(type) != builtinSymbolResolver.intDatatype(bound)) {
            acceptError(
                    "A multiplicity bound must be an integer (got " + formatType(type) + ").",
                    bound,
                    OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    @Check
    public void checkIndexingTypes(IndexingSuffixExpression expression) {
        requireNumeric(expression.getIndex(), "array index must be numeric");
        var primary = expression.getPrimary();
        if (primary == null) {
            return;
        }
        var primaryType = evaluateTypeSafely(primary);
        if (primaryType == null || primaryType.getRange() == null) {
            return;
        }
        var upper = primaryType.getRange().getUpperBound();
        if (upper != RangeEvaluation.INFINITY
                && upper <= 1
                && primaryType.getRange().getLowerBound() <= 1) {
            acceptError(
                    "Cannot index a non-array value (multiplicity "
                            + primaryType.getRange().getLowerBound()
                            + ".."
                            + upper
                            + ").",
                    expression,
                    OxstsIssueCodes.TYPE_MISMATCH);
        }
    }

    // the compiler indexes only the slots of a variable
    @Check
    public void checkArrayLiteralNotIndexed(IndexingSuffixExpression expression) {
        if (expression.getPrimary() instanceof ArrayLiteral) {
            acceptError(
                    "Indexing an array literal is not yet supported by the compiler; index an array variable.",
                    expression,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
    }

    @Check
    public void checkRepeatingArrayLiteralPlacement(ArrayLiteral arrayLiteral) {
        if (!arrayLiteral.isRepeatsLast()) {
            return;
        }
        if (arrayLiteral.eContainer() instanceof VariableDeclaration variable
                && variable.getExpression() == arrayLiteral
                && variable.getTypeSpecification() != null
                && typeCompatibility.isArray(variable.getTypeSpecification())) {
            return;
        }
        acceptError(
                "An array literal ending in '...' takes its length from a declaration, so it is only the initial value of an array variable.",
                arrayLiteral,
                OxstsIssueCodes.TYPE_MISMATCH);
    }

    @Check
    public void checkArrayLiteralHomogeneous(ArrayLiteral arrayLiteral) {
        var values = arrayLiteral.getValues();
        if (values.size() < 2) {
            return;
        }
        var firstType = evaluateTypeSafely(values.getFirst());
        if (firstType == null) {
            return;
        }
        for (int i = 1; i < values.size(); i++) {
            var elementType = evaluateTypeSafely(values.get(i));
            if (elementType == null) {
                continue;
            }
            if (!typeCompatibility.isComparable(firstType, elementType, arrayLiteral)) {
                acceptError(
                        "Array literal elements must share a common type; element "
                                + i
                                + " has type "
                                + formatType(elementType)
                                + " but the first has type "
                                + formatType(firstType)
                                + ".",
                        arrayLiteral,
                        OxstsIssueCodes.TYPE_MISMATCH);
                return;
            }
        }
    }

    @Check
    public void checkParameterNotArray(ParameterDeclaration parameterDeclaration) {
        var typeSpecification = parameterDeclaration.getTypeSpecification();
        if (typeSpecification != null && typeCompatibility.isArray(typeSpecification)) {
            acceptError(
                    "Array parameters are not yet supported by the compiler; '"
                            + parameterDeclaration.getName()
                            + "' is an array.",
                    parameterDeclaration,
                    OxstsPackage.Literals.PARAMETER_DECLARATION__TYPE_SPECIFICATION,
                    0,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
    }
}
