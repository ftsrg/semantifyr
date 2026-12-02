/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes.Kind;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes.PatternType;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumLiteral;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralBoolean;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInteger;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralNothing;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralReal;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralString;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternConstant;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternUnary;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;

// the types of a clause's variables and the bindings of its literals, for the validator and the compiler alike
public class PatternClauses {

    public static final String ANONYMOUS = "_";

    public record Problem(EObject object, String message) {}

    // an assignment binds the variable side of an equality to the value of its other side
    public record Analysis(
            Map<String, PatternType> types,
            Set<String> bound,
            Map<PatternComparison, PatternVariable> assignments,
            List<Problem> problems) {}

    @Inject
    private PatternTypes patternTypes;

    public static PatternDefinition definitionOf(EObject object) {
        return EcoreUtil2.getContainerOfType(object, PatternDefinition.class);
    }

    // an atom standing alone or aggregated is a call of a relation, one inside a term reads a value
    public static boolean isTerm(PatternAtom atom) {
        return !(atom.eContainer() instanceof Conjunction)
                && atom.eContainingFeature() != OxstsPackage.Literals.PATTERN_AGGREGATION__ATOM;
    }

    public static boolean isNothing(PatternExpression expression) {
        return expression instanceof PatternConstant constant && constant.getValue() instanceof LiteralNothing;
    }

    // `f(x) == nothing` is the negative call of f's relation, `f(x) != nothing` the positive one
    public static PatternAtom absenceTestOrNull(PatternComparison comparison) {
        if (comparison.getOp() != ComparisonOp.EQ && comparison.getOp() != ComparisonOp.NOT_EQ) {
            return null;
        }
        if (isNothing(comparison.getRight()) && comparison.getLeft() instanceof PatternAtom atom) {
            return atom;
        }
        if (isNothing(comparison.getLeft()) && comparison.getRight() instanceof PatternAtom atom) {
            return atom;
        }
        return null;
    }

    public Analysis analyze(Conjunction clause) {
        return analyze(clause, inputsOf(definitionOf(clause)), new HashSet<>());
    }

    // a data parameter a clause does not bind is an input every call gives; a cycle of calls is refused elsewhere
    public Set<String> inputsOf(PatternDefinition definition) {
        return inputsOf(definition, new HashSet<>());
    }

    private Set<String> inputsOf(PatternDefinition definition, Set<PatternDefinition> visiting) {
        if (!(definition instanceof PatternDeclaration pattern) || !visiting.add(pattern)) {
            return Set.of();
        }
        var inputs = new LinkedHashSet<String>();
        for (var parameter : patternTypes.parametersOf(pattern)) {
            if (parameter.type() == null || parameter.type().isNode()) {
                continue;
            }
            for (var clause : pattern.getBodies()) {
                if (!analyze(clause, Set.of(), visiting).bound().contains(parameter.name())) {
                    inputs.add(parameter.name());
                    break;
                }
            }
        }
        visiting.remove(pattern);
        return inputs;
    }

    // the arguments a call gives to its callee's inputs, which the call itself does not bind
    public List<PatternVariable> inputArgumentsOf(PatternAtom atom) {
        return inputArgumentsOf(atom, new HashSet<>());
    }

    private List<PatternVariable> inputArgumentsOf(PatternAtom atom, Set<PatternDefinition> visiting) {
        if (!(atom.getSymbol() instanceof PatternDeclaration callee) || callee.eIsProxy()) {
            return List.of();
        }
        var inputs = inputsOf(callee, visiting);
        var parameters = callee.getParameters();
        var arguments = new ArrayList<PatternVariable>();
        for (int i = 0; i < parameters.size() && i < atom.getArguments().size(); i++) {
            if (inputs.contains(parameters.get(i).getName())) {
                arguments.add(atom.getArguments().get(i));
            }
        }
        return arguments;
    }

    private Analysis analyze(Conjunction clause, Set<String> inputs, Set<PatternDefinition> visiting) {
        var definition = definitionOf(clause);
        var types = new LinkedHashMap<String, PatternType>();
        var problems = new ArrayList<Problem>();
        for (var parameter : patternTypes.parametersOf(definition)) {
            if (parameter.type() != null) {
                types.put(parameter.name(), parameter.type());
            }
        }
        for (var atom : EcoreUtil2.getAllContentsOfType(clause, PatternAtom.class)) {
            var columns = columnsOrNull(atom);
            if (columns == null || columns.size() != atom.getArguments().size()) {
                continue;
            }
            for (int i = 0; i < columns.size(); i++) {
                unify(atom.getArguments().get(i), columns.get(i), types, problems);
            }
        }

        var bound = new HashSet<String>(inputs);
        for (var parameter : patternTypes.parametersOf(definition)) {
            if (parameter.type() != null && parameter.type().isNode()) {
                bound.add(parameter.name());
            }
        }
        for (var literal : clause.getLiterals()) {
            bindPositively(literal, bound, visiting);
        }
        var assignments = new LinkedHashMap<PatternComparison, PatternVariable>();
        var changed = true;
        while (changed) {
            changed = false;
            for (var literal : clause.getLiterals()) {
                if (literal instanceof PatternComparison comparison
                        && comparison.getOp() == ComparisonOp.EQ
                        && !assignments.containsKey(comparison)) {
                    changed |= bindThroughEquality(comparison, types, bound, assignments, problems);
                }
            }
        }
        return new Analysis(types, bound, assignments, problems);
    }

    // the columns an atom's arguments fill: a relation's, or a value's holder
    public List<PatternType> columnsOrNull(PatternAtom atom) {
        var symbol = atom.getSymbol();
        if (symbol == null || symbol.eIsProxy()) {
            return null;
        }
        if (isTerm(atom)) {
            return patternTypes.holderOfValueOrNull(symbol);
        }
        if (patternTypes.isTruthLiteral(symbol, atom.getArguments().size())) {
            return patternTypes.holderOfValueOrNull(symbol);
        }
        return patternTypes.relationOrNull(symbol);
    }

    private void unify(
            PatternVariable variable, PatternType type, Map<String, PatternType> types, List<Problem> problems) {
        var name = variable.getVariable();
        if (ANONYMOUS.equals(name) || type == null) {
            return;
        }
        var known = types.get(name);
        if (known == null || known.kind() == Kind.ANY) {
            types.put(name, type);
            return;
        }
        if (known.isNode() && type.isNode() || type.kind() == Kind.ANY) {
            return;
        }
        if (known.kind() != type.kind() || known.kind() == Kind.ENUM && known.domain() != type.domain()) {
            problems.add(new Problem(
                    variable,
                    "Variable '%s' stands for %s here and for %s elsewhere."
                            .formatted(name, describe(type), describe(known))));
        }
    }

    public static String describe(PatternType type) {
        if (type.isNode()) {
            return "an instance";
        }
        return "a value of '%s'".formatted(type.domain().getName());
    }

    private void bindPositively(PatternExpression literal, Set<String> bound, Set<PatternDefinition> visiting) {
        if (literal instanceof PatternAtom atom) {
            if (!atom.isNegated()) {
                var inputArguments = inputArgumentsOf(atom, visiting);
                for (var argument : atom.getArguments()) {
                    if (!inputArguments.contains(argument)) {
                        bound.add(argument.getVariable());
                    }
                }
            }
            return;
        }
        if (literal instanceof PatternComparison comparison) {
            var absence = absenceTestOrNull(comparison);
            if (absence != null) {
                if (comparison.getOp() == ComparisonOp.NOT_EQ) {
                    bindArguments(absence, bound);
                }
                return;
            }
            for (var atom : EcoreUtil2.getAllContentsOfType(comparison, PatternAtom.class)) {
                if (EcoreUtil2.getContainerOfType(atom, PatternAggregation.class) == null) {
                    bindArguments(atom, bound);
                }
            }
        }
    }

    private static void bindArguments(PatternAtom atom, Set<String> bound) {
        for (var argument : atom.getArguments()) {
            bound.add(argument.getVariable());
        }
    }

    // a data variable bound nowhere else takes the value of the other side, an instance variable the other's instance
    private boolean bindThroughEquality(
            PatternComparison comparison,
            Map<String, PatternType> types,
            Set<String> bound,
            Map<PatternComparison, PatternVariable> assignments,
            List<Problem> problems) {
        var left = comparison.getLeft();
        var right = comparison.getRight();
        if (left instanceof PatternVariable leftVariable && right instanceof PatternVariable rightVariable) {
            var leftName = leftVariable.getVariable();
            var rightName = rightVariable.getVariable();
            var leftType = types.get(leftName);
            var rightType = types.get(rightName);
            if ((leftType == null || leftType.isNode()) && (rightType == null || rightType.isNode())) {
                return bound.contains(leftName) && bound.add(rightName)
                        || bound.contains(rightName) && bound.add(leftName);
            }
        }
        if (left instanceof PatternVariable variable
                && assign(comparison, variable, right, types, bound, assignments, problems)) {
            return true;
        }
        return right instanceof PatternVariable variable
                && assign(comparison, variable, left, types, bound, assignments, problems);
    }

    private boolean assign(
            PatternComparison comparison,
            PatternVariable variable,
            PatternExpression value,
            Map<String, PatternType> types,
            Set<String> bound,
            Map<PatternComparison, PatternVariable> assignments,
            List<Problem> problems) {
        var name = variable.getVariable();
        if (ANONYMOUS.equals(name) || bound.contains(name) || isNothing(value) || !inputsBound(value, bound)) {
            return false;
        }
        var type = typeOf(value, types);
        if (type == null || type.isNode()) {
            return false;
        }
        unify(variable, type, types, problems);
        bound.add(name);
        assignments.put(comparison, variable);
        return true;
    }

    private static boolean inputsBound(PatternExpression value, Set<String> bound) {
        for (var variable : EcoreUtil2.getAllContentsOfType(value, PatternVariable.class)) {
            if (EcoreUtil2.getContainerOfType(variable, PatternAggregation.class) == null
                    && !(variable.eContainer() instanceof PatternAtom)
                    && !bound.contains(variable.getVariable())) {
                return false;
            }
        }
        if (value instanceof PatternVariable variable) {
            return bound.contains(variable.getVariable());
        }
        return true;
    }

    // the value type of a term, null where it has none or another check says why
    public PatternType typeOf(PatternExpression expression, Map<String, PatternType> types) {
        return switch (expression) {
            case PatternConstant constant -> typeOf(constant);
            case PatternVariable variable -> types.get(variable.getVariable());
            case PatternAtom atom -> {
                if (!isTerm(atom) || patternTypes.holderOfValueOrNull(atom.getSymbol()) == null) {
                    yield null;
                }
                yield patternTypes.valueTypeOrNull((FeatureDeclaration) atom.getSymbol());
            }
            case PatternUnary unary -> numericOrNull(typeOf(unary.getBody(), types));
            case PatternArithmetic arithmetic -> {
                var left = numericOrNull(typeOf(arithmetic.getLeft(), types));
                var right = numericOrNull(typeOf(arithmetic.getRight(), types));
                if (left == null || right == null) {
                    yield null;
                }
                if (left.kind() == Kind.ANY || right.kind() == Kind.ANY) {
                    yield left.kind() == Kind.ANY ? left : right;
                }
                if (left.kind() == Kind.INT && right.kind() == Kind.INT) {
                    yield left;
                }
                yield patternTypes.realType(arithmetic);
            }
            case PatternAggregation aggregation -> {
                if (aggregation.getAggregator() == PatternAggregator.COUNT) {
                    yield patternTypes.intType(aggregation);
                }
                if (aggregation.getValue() == null) {
                    yield null;
                }
                yield numericOrNull(typeOf(aggregation.getValue(), types));
            }
            case PatternComparison comparison -> patternTypes.boolType(comparison);
            default -> null;
        };
    }

    private PatternType typeOf(PatternConstant constant) {
        return switch (constant.getValue()) {
            case LiteralInteger _ -> patternTypes.intType(constant);
            case LiteralReal _ -> patternTypes.realType(constant);
            case LiteralBoolean _ -> patternTypes.boolType(constant);
            case LiteralString _ -> patternTypes.stringType(constant);
            case ElementReference reference
            when reference.getElement() instanceof EnumLiteral literal ->
                new PatternType(Kind.ENUM, (EnumDeclaration) literal.eContainer());
            default -> null;
        };
    }

    private static PatternType numericOrNull(PatternType type) {
        if (type == null || !(type.isNumeric() || type.kind() == Kind.ANY)) {
            return null;
        }
        return type;
    }
}
