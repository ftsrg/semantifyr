/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics.expression;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.*;
import java.math.BigDecimal;
import org.eclipse.emf.ecore.EObject;

public class ConstantExpressionEvaluator extends ExpressionEvaluator<ExpressionEvaluation> {

    @Inject
    protected ConstantElementValueEvaluatorProvider elementValueEvaluatorProvider;

    protected ElementValueEvaluator<ExpressionEvaluation> getElementValueEvaluator(EObject context) {
        return elementValueEvaluatorProvider.getEvaluator(context);
    }

    @Override
    protected ExpressionEvaluation visit(RangeExpression expression) {
        var left = evaluate(expression.getLeft());
        var right = evaluate(expression.getRight());

        return RangeEvaluation.of(left, right, expression.isExclusive());
    }

    @Override
    protected ExpressionEvaluation visit(ComparisonOperator expression) {
        var left = evaluate(expression.getLeft());
        var right = evaluate(expression.getRight());

        if (left instanceof IntegerEvaluation(var lValue) && right instanceof IntegerEvaluation(var rValue)) {
            return switch (expression.getOp()) {
                case LESS -> new BooleanEvaluation(lValue < rValue);
                case LESS_EQ -> new BooleanEvaluation(lValue <= rValue);
                case GREATER -> new BooleanEvaluation(lValue > rValue);
                case GREATER_EQ -> new BooleanEvaluation(lValue >= rValue);
                case EQ -> new BooleanEvaluation(lValue == rValue);
                case NOT_EQ -> new BooleanEvaluation(lValue != rValue);
            };
        }

        if (left instanceof RealEvaluation(var lValue) && right instanceof RealEvaluation(var rValue)) {
            var comparison = exactValue(lValue).compareTo(exactValue(rValue));
            return switch (expression.getOp()) {
                case LESS -> new BooleanEvaluation(comparison < 0);
                case LESS_EQ -> new BooleanEvaluation(comparison <= 0);
                case GREATER -> new BooleanEvaluation(comparison > 0);
                case GREATER_EQ -> new BooleanEvaluation(comparison >= 0);
                case EQ -> new BooleanEvaluation(comparison == 0);
                case NOT_EQ -> new BooleanEvaluation(comparison != 0);
            };
        }

        if (left instanceof BooleanEvaluation(var lValue) && right instanceof BooleanEvaluation(var rValue)) {
            return switch (expression.getOp()) {
                case EQ -> new BooleanEvaluation(lValue == rValue);
                case NOT_EQ -> new BooleanEvaluation(lValue != rValue);
                default -> throw EvaluationFailureException.at(expression, "Boolean expression can only be == or !=!");
            };
        }

        if (left instanceof EnumLiteralEvaluation(var lValue) && right instanceof EnumLiteralEvaluation(var rValue)) {
            return switch (expression.getOp()) {
                case EQ -> new BooleanEvaluation(lValue == rValue);
                case NOT_EQ -> new BooleanEvaluation(lValue != rValue);
                default -> throw EvaluationFailureException.at(expression, "Boolean expression can only be == or !=!");
            };
        }

        throw EvaluationFailureException.at(expression, "Left and right are not supported expressions!");
    }

    @Override
    protected ExpressionEvaluation visit(ArithmeticBinaryOperator expression) {
        var left = evaluate(expression.getLeft());
        var right = evaluate(expression.getRight());

        if (left instanceof IntegerEvaluation(int lValue) && right instanceof IntegerEvaluation(int rValue)) {
            long value = switch (expression.getOp()) {
                case ADD -> (long) lValue + rValue;
                case SUB -> (long) lValue - rValue;
                case MUL -> (long) lValue * rValue;
                case DIV -> {
                    if (rValue == 0) {
                        throw EvaluationFailureException.at(expression, "Division by zero!");
                    }
                    yield (long) lValue / rValue;
                }
            };
            return integerEvaluation(expression, value);
        }

        if (isNumber(left) && isNumber(right)) {
            return realArithmetic(expression, exactValue(left), exactValue(right));
        }

        throw EvaluationFailureException.at(expression, "Left and right are not numeric expressions!");
    }

    private static boolean isNumber(ExpressionEvaluation evaluation) {
        return evaluation instanceof IntegerEvaluation || evaluation instanceof RealEvaluation;
    }

    // a real literal denotes the decimal it is written as, so reals are evaluated exactly
    private static BigDecimal exactValue(ExpressionEvaluation evaluation) {
        return switch (evaluation) {
            case IntegerEvaluation(int value) -> BigDecimal.valueOf(value);
            case RealEvaluation(double value) -> exactValue(value);
            default -> throw new IllegalStateException("Not a numeric evaluation: " + evaluation);
        };
    }

    private static BigDecimal exactValue(double value) {
        return new BigDecimal(Double.toString(value));
    }

    private static RealEvaluation realArithmetic(
            ArithmeticBinaryOperator expression, BigDecimal left, BigDecimal right) {
        BigDecimal value;
        try {
            value = switch (expression.getOp()) {
                case ADD -> left.add(right);
                case SUB -> left.subtract(right);
                case MUL -> left.multiply(right);
                case DIV -> {
                    if (right.signum() == 0) {
                        throw EvaluationFailureException.at(expression, "Division by zero!");
                    }
                    yield left.divide(right);
                }
            };
        } catch (ArithmeticException e) {
            throw EvaluationFailureException.at(expression, "The quotient has no finite decimal form!");
        }
        var result = value.doubleValue();
        if (!Double.isFinite(result) || exactValue(result).compareTo(value) != 0) {
            throw EvaluationFailureException.at(
                    expression,
                    "The value " + value.toPlainString() + " lies outside the reals the compiler evaluates!");
        }
        return new RealEvaluation(result);
    }

    // int is the mathematical integer, so a value the evaluation cannot hold is no value rather than a wrapped one
    private static IntegerEvaluation integerEvaluation(Expression expression, long value) {
        if (value < Integer.MIN_VALUE || value > Integer.MAX_VALUE) {
            throw EvaluationFailureException.at(
                    expression, "The value " + value + " lies outside the integers the compiler evaluates!");
        }
        return new IntegerEvaluation((int) value);
    }

    @Override
    protected ExpressionEvaluation visit(BooleanOperator expression) {
        var left = evaluate(expression.getLeft());
        var right = evaluate(expression.getRight());

        if (left instanceof BooleanEvaluation(boolean lValue) && right instanceof BooleanEvaluation(boolean rValue)) {
            return switch (expression.getOp()) {
                case OR -> new BooleanEvaluation(lValue || rValue);
                case AND -> new BooleanEvaluation(lValue && rValue);
                case XOR -> new BooleanEvaluation(lValue ^ rValue);
            };
        }

        throw EvaluationFailureException.at(expression, "Left and right are not boolean expressions!");
    }

    @Override
    protected ExpressionEvaluation visit(ArithmeticUnaryOperator expression) {
        var body = evaluate(expression.getBody());

        if (body instanceof IntegerEvaluation(int value)) {
            return switch (expression.getOp()) {
                case MINUS -> integerEvaluation(expression, -(long) value);
                case PLUS -> body;
            };
        }

        if (body instanceof RealEvaluation(double value)) {
            return switch (expression.getOp()) {
                case MINUS -> new RealEvaluation(-value);
                case PLUS -> body;
            };
        }

        throw EvaluationFailureException.at(expression, "Body is not an integer or real expression!");
    }

    @Override
    protected ExpressionEvaluation visit(NegationOperator expression) {
        var evaluation = evaluate(expression.getBody());

        if (evaluation instanceof BooleanEvaluation(boolean value)) {
            return new BooleanEvaluation(!value);
        }

        throw EvaluationFailureException.at(expression, "Expression body is not a boolean expression!");
    }

    @Override
    protected ExpressionEvaluation visit(AG expression) {
        throw EvaluationFailureException.at(expression, "AG expressions are not constant evaluable!");
    }

    @Override
    protected ExpressionEvaluation visit(EF expression) {
        throw EvaluationFailureException.at(expression, "EF expressions are not constant evaluable!");
    }

    @Override
    protected ExpressionEvaluation visit(ArrayLiteral expression) {
        return new ArrayEvaluation(
                expression.getValues().stream().map(this::evaluate).toList());
    }

    @Override
    protected ExpressionEvaluation visit(RecordLiteral expression) {
        throw EvaluationFailureException.at(expression, "Record literals are not compile-time values!");
    }

    @Override
    protected ExpressionEvaluation visit(LiteralInfinity expression) {
        return InfinityEvaluation.INSTANCE;
    }

    @Override
    protected ExpressionEvaluation visit(LiteralReal expression) {
        return new RealEvaluation(expression.getValue());
    }

    @Override
    protected ExpressionEvaluation visit(LiteralInteger expression) {
        return new IntegerEvaluation(expression.getValue());
    }

    @Override
    protected ExpressionEvaluation visit(LiteralString expression) {
        return new StringEvaluation(expression.getValue());
    }

    @Override
    protected ExpressionEvaluation visit(LiteralBoolean expression) {
        return new BooleanEvaluation(expression.isValue());
    }

    @Override
    protected ExpressionEvaluation visit(LiteralNothing expression) {
        return NothingEvaluation.INSTANCE;
    }

    @Override
    protected ExpressionEvaluation visit(ElementReference expression) {
        return evaluateElement(expression.getElement());
    }

    public ExpressionEvaluation evaluateElement(NamedElement element) {
        if (element.eIsProxy()) {
            throw new IllegalStateException(
                    SourceLocation.prefixFor(element) + "Element could not be resolved (unresolved proxy).");
        }

        return getElementValueEvaluator(element).evaluate(element);
    }

    @Override
    protected ExpressionEvaluation visit(SelfReference expression) {
        throw EvaluationFailureException.at(expression, "This evaluator can only evaluate constant expressions!");
    }

    @Override
    protected ExpressionEvaluation visit(NavigationSuffixExpression expression) {
        throw EvaluationFailureException.at(expression, "This evaluator can only evaluate constant expressions!");
    }

    @Override
    protected ExpressionEvaluation visit(CallSuffixExpression expression) {
        // TODO: implement with global functions
        throw EvaluationFailureException.at(expression, "This evaluator can only evaluate constant expressions!");
    }

    @Override
    protected ExpressionEvaluation visit(IndexingSuffixExpression expression) {
        throw EvaluationFailureException.at(expression, "This evaluator can only evaluate constant expressions!");
    }

    @Override
    protected ExpressionEvaluation visit(CastExpression expression) {
        // A cast preserves the runtime value; only the static type changes.
        // The validator catches incompatible casts ahead of time.
        return evaluate(expression.getBody());
    }

    @Override
    protected ExpressionEvaluation visit(IfThenElse expression) {
        var guard = evaluate(expression.getGuard());
        if (guard instanceof BooleanEvaluation(var value)) {
            return value ? evaluate(expression.getThen()) : evaluate(expression.getElse());
        }

        throw EvaluationFailureException.at(expression, "if-then-else guard did not evaluate to a boolean: " + guard);
    }
}
