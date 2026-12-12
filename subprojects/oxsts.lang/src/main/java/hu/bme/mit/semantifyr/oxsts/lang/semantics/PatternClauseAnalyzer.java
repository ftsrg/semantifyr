/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType.Kind;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OnResourceSetChangeEvictingCache;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AggregationOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumLiteral;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralBoolean;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralInteger;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralReal;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.LiteralString;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternConstant;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternUnary;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Stream;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.util.Tuples;

public class PatternClauseAnalyzer {

    private static final String ANALYSIS_CACHE_KEY =
            "hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer.ANALYSIS_CACHE_KEY";

    private static final String INPUTS_CACHE_KEY =
            "hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer.INPUTS_CACHE_KEY";

    public record Problem(EObject object, String message) {}

    public record ClauseAnalysis(
            Map<NamedElement, PatternType> types,
            Set<NamedElement> bound,
            Map<PatternComparison, PatternVariableReference> assignments,
            List<Problem> problems) {}

    public record ClauseVariant(
            Map<PatternAtom, Kind> readKinds,
            Map<NamedElement, PatternType> types,
            Map<NamedElement, Kind> kinds,
            Map<PatternComparison, PatternVariableReference> assignments) {}

    @Inject
    private PatternTypeResolver patternTypeResolver;

    @Inject
    private OnResourceSetChangeEvictingCache cache;

    public ClauseAnalysis analyze(Conjunction clause) {
        return cache.get(Tuples.create(ANALYSIS_CACHE_KEY, clause), clause.eResource(), () -> {
            var definition = EcoreUtil2.getContainerOfType(clause, PatternDefinition.class);
            return analyzeWithInputs(clause, inputsOf(definition), this::inputsOf);
        });
    }

    public Set<NamedElement> inputsOf(PatternDefinition definition) {
        return cache.get(Tuples.create(INPUTS_CACHE_KEY, definition), definition.eResource(), () -> {
            return collectInputs(definition, new HashSet<>());
        });
    }

    private Set<NamedElement> collectInputs(PatternDefinition definition, Set<PatternDefinition> visiting) {
        if (!(definition instanceof PatternDeclaration pattern) || !visiting.add(pattern)) {
            return Set.of();
        }
        Function<PatternDeclaration, Set<NamedElement>> calleeInputs = callee -> {
            return collectInputs(callee, visiting);
        };
        var inputs = new LinkedHashSet<NamedElement>();
        for (var parameter : patternTypeResolver.parametersOf(pattern)) {
            if (parameter.type() == null || parameter.type().isNode()) {
                continue;
            }
            for (var clause : pattern.getBodies()) {
                if (!analyzeWithInputs(clause, Set.of(), calleeInputs).bound().contains(parameter.variable())) {
                    inputs.add(parameter.variable());
                    break;
                }
            }
        }
        visiting.remove(pattern);
        return inputs;
    }

    public List<PatternVariableReference> inputArgumentsOf(PatternAtom atom) {
        return collectInputArguments(atom, this::inputsOf);
    }

    private static List<PatternVariableReference> collectInputArguments(
            PatternAtom atom, Function<PatternDeclaration, Set<NamedElement>> calleeInputs) {
        if (!(atom.getSymbol() instanceof PatternDeclaration callee) || callee.eIsProxy()) {
            return List.of();
        }
        var inputs = calleeInputs.apply(callee);
        var parameters = callee.getParameters();
        var arguments = new ArrayList<PatternVariableReference>();
        for (int i = 0; i < parameters.size() && i < atom.getArguments().size(); i++) {
            if (inputs.contains(parameters.get(i))) {
                arguments.add(atom.getArguments().get(i));
            }
        }
        return arguments;
    }

    private ClauseAnalysis analyzeWithInputs(
            Conjunction clause,
            Set<NamedElement> inputs,
            Function<PatternDeclaration, Set<NamedElement>> calleeInputs) {
        var definition = EcoreUtil2.getContainerOfType(clause, PatternDefinition.class);
        var builder = new ClauseAnalysisBuilder(patternTypeResolver.parametersOf(definition), inputs, calleeInputs);
        for (var atom : EcoreUtil2.getAllContentsOfType(clause, PatternAtom.class)) {
            var columns = columnsOrNull(atom);
            if (columns == null || columns.size() != atom.getArguments().size()) {
                continue;
            }
            for (int i = 0; i < columns.size(); i++) {
                builder.unify(atom.getArguments().get(i), columns.get(i));
            }
        }
        for (var literal : clause.getLiterals()) {
            builder.bindPositively(literal);
        }
        var changed = true;
        while (changed) {
            changed = false;
            for (var literal : clause.getLiterals()) {
                if (literal instanceof PatternComparison comparison && comparison.getOp() == ComparisonOp.EQ) {
                    changed |= builder.bindThroughEquality(comparison);
                }
            }
        }
        return builder.build();
    }

    private List<PatternType> columnsOrNull(PatternAtom atom) {
        var symbol = atom.getSymbol();
        if (symbol == null || symbol.eIsProxy()) {
            return null;
        }
        if (OxstsUtils.isTerm(atom)
                || patternTypeResolver.readsAsTruth(symbol, atom.getArguments().size())) {
            if (!patternTypeResolver.readsAsValue(symbol)) {
                return null;
            }
            return Stream.ofNullable(patternTypeResolver.holderTypeOrNull((FeatureDeclaration) symbol))
                    .toList();
        }
        return patternTypeResolver.relationColumnsOrNull(symbol);
    }

    private class ClauseAnalysisBuilder {

        private final Function<PatternDeclaration, Set<NamedElement>> calleeInputs;

        private final Map<NamedElement, PatternType> types = new LinkedHashMap<>();

        private final Set<NamedElement> bound = new HashSet<>();

        private final Map<PatternComparison, PatternVariableReference> assignments = new LinkedHashMap<>();

        private final List<Problem> problems = new ArrayList<>();

        ClauseAnalysisBuilder(
                List<PatternTypeResolver.Parameter> parameters,
                Set<NamedElement> inputs,
                Function<PatternDeclaration, Set<NamedElement>> calleeInputs) {
            this.calleeInputs = calleeInputs;
            bound.addAll(inputs);
            for (var parameter : parameters) {
                if (parameter.type() == null) {
                    continue;
                }
                types.put(parameter.variable(), parameter.type());
                if (parameter.type().isNode()) {
                    bound.add(parameter.variable());
                }
            }
        }

        void unify(PatternVariableReference reference, PatternType type) {
            if (OxstsUtils.isSingleton(reference) || type == null) {
                return;
            }
            var variable = reference.getVariable();
            var known = types.get(variable);
            if (known == null || known.kind() == Kind.ANY) {
                types.put(variable, type);
                return;
            }
            if (!known.agrees(type)) {
                problems.add(new Problem(
                        reference,
                        "Variable '%s' stands for %s here and for %s elsewhere."
                                .formatted(variable.getName(), type.describe(), known.describe())));
            }
        }

        void bindPositively(PatternExpression literal) {
            if (literal instanceof PatternAtom atom) {
                if (!atom.isNegated()) {
                    var inputArguments = collectInputArguments(atom, calleeInputs);
                    for (var argument : atom.getArguments()) {
                        if (!inputArguments.contains(argument)) {
                            bound.add(argument.getVariable());
                        }
                    }
                }
                return;
            }
            if (literal instanceof PatternComparison comparison) {
                var absence = OxstsUtils.absenceTestedAtomOrNull(comparison);
                if (absence != null) {
                    if (comparison.getOp() == ComparisonOp.NOT_EQ) {
                        bindArguments(absence);
                    }
                    return;
                }
                for (var atom : EcoreUtil2.getAllContentsOfType(comparison, PatternAtom.class)) {
                    if (EcoreUtil2.getContainerOfType(atom, PatternAggregation.class) == null) {
                        bindArguments(atom);
                    }
                }
            }
        }

        void bindArguments(PatternAtom atom) {
            for (var argument : atom.getArguments()) {
                bound.add(argument.getVariable());
            }
        }

        boolean bindThroughEquality(PatternComparison comparison) {
            if (assignments.containsKey(comparison)) {
                return false;
            }
            var left = comparison.getLeft();
            var right = comparison.getRight();
            if (left instanceof PatternVariableReference leftReference
                    && right instanceof PatternVariableReference rightReference) {
                var leftVariable = leftReference.getVariable();
                var rightVariable = rightReference.getVariable();
                var leftType = types.get(leftVariable);
                var rightType = types.get(rightVariable);
                if ((leftType == null || leftType.isNode()) && (rightType == null || rightType.isNode())) {
                    if (bound.contains(leftVariable) == bound.contains(rightVariable)) {
                        return false;
                    }
                    bound.add(leftVariable);
                    bound.add(rightVariable);
                    return true;
                }
            }
            if (left instanceof PatternVariableReference reference && assign(comparison, reference, right)) {
                return true;
            }
            return right instanceof PatternVariableReference reference && assign(comparison, reference, left);
        }

        boolean assign(PatternComparison comparison, PatternVariableReference reference, PatternExpression value) {
            var variable = reference.getVariable();
            if (OxstsUtils.isSingleton(reference)
                    || bound.contains(variable)
                    || OxstsUtils.isNothing(value)
                    || !inputsBound(value)) {
                return false;
            }
            var type = typeOrNull(value, types);
            if (type == null || type.isNode()) {
                return false;
            }
            var declared = types.get(variable);
            if (declared == null
                    || declared.kind() == Kind.ANY
                    || !declared.kind().accepts(type.kind())) {
                unify(reference, type);
            }
            bound.add(variable);
            assignments.put(comparison, reference);
            return true;
        }

        boolean inputsBound(PatternExpression value) {
            for (var reference : EcoreUtil2.getAllContentsOfType(value, PatternVariableReference.class)) {
                if (EcoreUtil2.getContainerOfType(reference, PatternAggregation.class) == null
                        && !(reference.eContainer() instanceof PatternAtom)
                        && !bound.contains(reference.getVariable())) {
                    return false;
                }
            }
            if (value instanceof PatternVariableReference reference) {
                return bound.contains(reference.getVariable());
            }
            return true;
        }

        ClauseAnalysis build() {
            return new ClauseAnalysis(types, bound, assignments, problems);
        }
    }

    public PatternType typeOrNull(PatternExpression expression, Map<NamedElement, PatternType> types) {
        return resolveTypeOrNull(expression, types, Map.of());
    }

    private PatternType resolveTypeOrNull(
            PatternExpression expression, Map<NamedElement, PatternType> types, Map<PatternAtom, Kind> readKinds) {
        return switch (expression) {
            case PatternConstant constant -> constantTypeOrNull(constant);
            case PatternVariableReference reference -> types.get(reference.getVariable());
            case PatternAtom atom -> {
                if (!OxstsUtils.isTerm(atom) || !patternTypeResolver.readsAsValue(atom.getSymbol())) {
                    yield null;
                }
                if (readKinds.containsKey(atom)) {
                    yield new PatternType(readKinds.get(atom), null);
                }
                yield patternTypeResolver.heldTypeOrNull((FeatureDeclaration) atom.getSymbol());
            }
            case PatternUnary unary -> numericOrNull(resolveTypeOrNull(unary.getBody(), types, readKinds));
            case PatternArithmetic arithmetic -> {
                var left = numericOrNull(resolveTypeOrNull(arithmetic.getLeft(), types, readKinds));
                var right = numericOrNull(resolveTypeOrNull(arithmetic.getRight(), types, readKinds));
                if (left == null || right == null) {
                    yield null;
                }
                if (left.kind() == Kind.ANY || right.kind() == Kind.ANY) {
                    yield left.kind() == Kind.ANY ? left : right;
                }
                if (left.kind().promotedWithOrNull(right.kind()) == Kind.INT) {
                    yield left;
                }
                yield patternTypeResolver.realType(arithmetic);
            }
            case PatternAggregation aggregation -> {
                if (aggregation.getOp() == AggregationOp.COUNT) {
                    yield patternTypeResolver.intType(aggregation);
                }
                if (aggregation.getValue() == null) {
                    yield null;
                }
                yield numericOrNull(resolveTypeOrNull(aggregation.getValue(), types, readKinds));
            }
            case PatternComparison comparison -> patternTypeResolver.boolType(comparison);
            default -> null;
        };
    }

    private PatternType constantTypeOrNull(PatternConstant constant) {
        return switch (constant.getValue()) {
            case LiteralInteger _ -> patternTypeResolver.intType(constant);
            case LiteralReal _ -> patternTypeResolver.realType(constant);
            case LiteralBoolean _ -> patternTypeResolver.boolType(constant);
            case LiteralString _ -> patternTypeResolver.stringType(constant);
            case ElementReference reference
            when reference.getElement() instanceof EnumLiteral literal ->
                new PatternType(Kind.ENUM, (EnumDeclaration) literal.eContainer());
            default -> null;
        };
    }

    private static PatternType numericOrNull(PatternType type) {
        if (type == null || !type.admitsNumeric()) {
            return null;
        }
        return type;
    }

    public List<ClauseVariant> variantsOf(Conjunction clause) {
        var analysis = analyze(clause);
        List<Map<PatternAtom, Kind>> assignments = List.of(Map.of());
        for (var read : anyReadsOf(clause)) {
            var extended = new ArrayList<Map<PatternAtom, Kind>>();
            for (var assignment : assignments) {
                for (var kind : Kind.concreteValues()) {
                    var readKinds = new LinkedHashMap<>(assignment);
                    readKinds.put(read, kind);
                    extended.add(readKinds);
                }
            }
            assignments = extended;
        }
        var variants = new ArrayList<ClauseVariant>();
        for (var readKinds : assignments) {
            if (!readsAgree(analysis, readKinds)) {
                continue;
            }
            var types = typesUnder(analysis, readKinds);
            var kinds = variableKindsOrNull(clause, types, readKinds);
            if (kinds == null) {
                continue;
            }
            var variant = new ClauseVariant(readKinds, types, kinds, analysis.assignments());
            if (termsAreTyped(clause, variant)) {
                variants.add(variant);
            }
        }
        return variants;
    }

    public boolean readsAny(Conjunction clause) {
        return !anyReadsOf(clause).isEmpty();
    }

    public boolean isNegatedAnyRead(PatternAtom atom) {
        return atom.isNegated() && readsAnyValue(atom);
    }

    private boolean readsAnyValue(PatternAtom atom) {
        return !OxstsUtils.isTerm(atom)
                && readsAnyFeature(atom)
                && atom.getArguments().size()
                        == patternTypeResolver.holderArityOf((FeatureDeclaration) atom.getSymbol()) + 1;
    }

    private boolean readsAnyFeature(PatternAtom atom) {
        return atom.getSymbol() instanceof FeatureDeclaration feature
                && !feature.eIsProxy()
                && patternTypeResolver.heldTypeOrNull(feature) instanceof PatternType value
                && value.kind() == Kind.ANY;
    }

    private List<PatternAtom> anyReadsOf(Conjunction clause) {
        var reads = new ArrayList<PatternAtom>();
        for (var atom : EcoreUtil2.getAllContentsOfType(clause, PatternAtom.class)) {
            if (!readsAnyFeature(atom)) {
                continue;
            }
            if (atom.eContainer() instanceof PatternComparison comparison
                    && OxstsUtils.absenceTestedAtomOrNull(comparison) != null) {
                if (comparison.getOp() == ComparisonOp.NOT_EQ) {
                    reads.add(atom);
                }
                continue;
            }
            if (OxstsUtils.isTerm(atom) || !atom.isNegated() && readsAnyValue(atom)) {
                reads.add(atom);
            }
        }
        return reads;
    }

    private static NamedElement readValueOrNull(PatternAtom read) {
        if (OxstsUtils.isTerm(read)) {
            return null;
        }
        var value = read.getArguments().getLast();
        if (OxstsUtils.isSingleton(value)) {
            return null;
        }
        return value.getVariable();
    }

    private static boolean readsAgree(ClauseAnalysis analysis, Map<PatternAtom, Kind> readKinds) {
        var kinds = new HashMap<NamedElement, Kind>();
        for (var entry : readKinds.entrySet()) {
            var variable = readValueOrNull(entry.getKey());
            if (variable == null) {
                continue;
            }
            var analyzed = analysis.types().get(variable);
            if (analyzed != null && analyzed.kind() != Kind.ANY && analyzed.kind() != entry.getValue()) {
                return false;
            }
            var known = kinds.putIfAbsent(variable, entry.getValue());
            if (known != null && known != entry.getValue()) {
                return false;
            }
        }
        return true;
    }

    private Map<NamedElement, PatternType> typesUnder(ClauseAnalysis analysis, Map<PatternAtom, Kind> readKinds) {
        var types = new LinkedHashMap<>(analysis.types());
        for (var entry : readKinds.entrySet()) {
            var variable = readValueOrNull(entry.getKey());
            if (variable != null) {
                types.put(variable, new PatternType(entry.getValue(), null));
            }
        }
        for (var assignment : analysis.assignments().entrySet()) {
            var variable = assignment.getValue().getVariable();
            var known = types.get(variable);
            if (known != null && known.kind() == Kind.ANY) {
                var value = resolveTypeOrNull(
                        OxstsUtils.assignedValueOf(assignment.getKey(), assignment.getValue()), types, readKinds);
                if (value != null) {
                    types.put(variable, new PatternType(value.kind(), null));
                }
            }
        }
        return types;
    }

    private Map<NamedElement, Kind> variableKindsOrNull(
            Conjunction clause, Map<NamedElement, PatternType> types, Map<PatternAtom, Kind> readKinds) {
        var kinds = new HashMap<NamedElement, Kind>();
        for (var reference : EcoreUtil2.getAllContentsOfType(clause, PatternVariableReference.class)) {
            if (OxstsUtils.isSingleton(reference)) {
                continue;
            }
            var variable = reference.getVariable();
            var column = columnOrNull(reference, readKinds);
            var type = types.getOrDefault(variable, column);
            if (type == null) {
                kinds.putIfAbsent(variable, Kind.NODE);
            } else if (type.kind() != Kind.ANY) {
                kinds.putIfAbsent(variable, type.kind());
            } else if (column != null && column.kind() != Kind.ANY) {
                kinds.putIfAbsent(variable, column.kind());
            } else if (!isNegatedReadValue(reference)) {
                return null;
            }
        }
        return kinds;
    }

    private boolean isNegatedReadValue(PatternVariableReference reference) {
        return reference.eContainer() instanceof PatternAtom atom
                && isNegatedAnyRead(atom)
                && atom.getArguments().getLast() == reference;
    }

    public PatternType columnOrNull(PatternVariableReference reference, Map<PatternAtom, Kind> readKinds) {
        if (!(reference.eContainer() instanceof PatternAtom atom)) {
            return null;
        }
        var index = atom.getArguments().indexOf(reference);
        var readKind = readKinds.get(atom);
        if (readKind != null
                && !OxstsUtils.isTerm(atom)
                && index == atom.getArguments().size() - 1) {
            return new PatternType(readKind, null);
        }
        var columns = columnsOrNull(atom);
        if (columns == null || index >= columns.size()) {
            return null;
        }
        return columns.get(index);
    }

    private boolean termsAreTyped(Conjunction clause, ClauseVariant variant) {
        var numericOperands = new ArrayList<PatternExpression>();
        for (var unary : EcoreUtil2.getAllContentsOfType(clause, PatternUnary.class)) {
            numericOperands.add(unary.getBody());
        }
        for (var arithmetic : EcoreUtil2.getAllContentsOfType(clause, PatternArithmetic.class)) {
            numericOperands.add(arithmetic.getLeft());
            numericOperands.add(arithmetic.getRight());
        }
        for (var aggregation : EcoreUtil2.getAllContentsOfType(clause, PatternAggregation.class)) {
            if (aggregation.getOp() != AggregationOp.COUNT && aggregation.getValue() != null) {
                numericOperands.add(aggregation.getValue());
            }
        }
        for (var operand : numericOperands) {
            var type = resolveTypeOrNull(operand, variant.types(), variant.readKinds());
            if (type != null && !type.kind().isNumeric()) {
                return false;
            }
        }
        for (var literal : clause.getLiterals()) {
            if (literal instanceof PatternComparison comparison && !isTypedComparison(comparison, variant)) {
                return false;
            }
        }
        return true;
    }

    private boolean isTypedComparison(PatternComparison comparison, ClauseVariant variant) {
        if (OxstsUtils.absenceTestedAtomOrNull(comparison) != null) {
            return true;
        }
        var types = variant.types();
        var readKinds = variant.readKinds();
        var assigned = variant.assignments().get(comparison);
        if (assigned != null) {
            var value = resolveTypeOrNull(OxstsUtils.assignedValueOf(comparison, assigned), types, readKinds);
            var declared = types.get(assigned.getVariable());
            if (value == null || declared == null) {
                return true;
            }
            return declared.kind().accepts(value.kind());
        }
        if (comparesAcrossKinds(comparison, variant)) {
            return comparison.getOp() == ComparisonOp.NOT_EQ;
        }
        var left = resolveTypeOrNull(comparison.getLeft(), types, readKinds);
        var right = resolveTypeOrNull(comparison.getRight(), types, readKinds);
        // an instance compared with a value is the validator's to refuse, not a reason to prune a kind
        if (left == null || right == null || left.isNode() || right.isNode()) {
            return true;
        }
        return new PatternType(left.kind(), null)
                .isComparableTo(new PatternType(right.kind(), null), comparison.getOp());
    }

    public boolean comparesAcrossKinds(PatternComparison comparison, ClauseVariant variant) {
        var left = resolveTypeOrNull(comparison.getLeft(), variant.types(), variant.readKinds());
        var right = resolveTypeOrNull(comparison.getRight(), variant.types(), variant.readKinds());
        return left != null
                && right != null
                && !left.isNode()
                && !right.isNode()
                && !new PatternType(left.kind(), null)
                        .isComparableTo(new PatternType(right.kind(), null), ComparisonOp.EQ);
    }

    public Set<NamedElement> sharedVariablesOf(PatternAggregation aggregation) {
        var shared = new LinkedHashSet<NamedElement>();
        for (var reference : EcoreUtil2.getAllContentsOfType(aggregation, PatternVariableReference.class)) {
            var variable = reference.getVariable();
            if (!EcoreUtil2.isAncestor(aggregation, variable)) {
                shared.add(variable);
            }
        }
        return shared;
    }
}
