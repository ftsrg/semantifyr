/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.PatternSymbolScope;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.OppositeHandler;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType.Kind;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.SubsetHandler;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.call.CallAnalysis;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OnResourceSetChangeEvictingCache;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AggregationOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DefiniteMultiplicity;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ElementReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternUnary;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TypeSpecification;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.linking.impl.LinkingHelper;
import org.eclipse.xtext.naming.IQualifiedNameConverter;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.nodemodel.INode;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.scoping.IScopeProvider;
import org.eclipse.xtext.validation.Check;

@SuppressWarnings("unused") // check functions are used by reflection
public class PatternValidator extends ComposedOxstsValidator {

    private static final String NOTHING_COMPARED_TO_DATA_FEATURE =
            "'nothing' is compared with '==' or '!=' to the value of a data feature only.";

    private static final String SINGLETON_AS_TERM =
            "'_' is no value: it is an argument of a call or an instance compared with '==' or '!='.";

    private static final String INVARIANT_CALLED =
            "'%s' is an invariant of a class, which is evaluated, not called.";

    private static final String FEATURES_CACHE_KEY =
            "hu.bme.mit.semantifyr.oxsts.lang.validation.PatternValidator.FEATURES_CACHE_KEY";

    @Inject
    private SubsetHandler subsetHandler;

    @Inject
    private OnResourceSetChangeEvictingCache cache;

    @Inject
    private IScopeProvider scopeProvider;

    @Inject
    private LinkingHelper linkingHelper;

    @Inject
    private OxstsQualifiedNameProvider qualifiedNameProvider;

    @Inject
    private IQualifiedNameConverter qualifiedNameConverter;

    @Inject
    private PatternTypeResolver patternTypeResolver;

    @Inject
    private PatternClauseAnalyzer patternClauseAnalyzer;

    @Inject
    private RedefinitionHandler redefinitionHandler;

    @Inject
    private OppositeHandler oppositeHandler;

    @Inject
    private CallAnalysis callAnalysis;

    @Check
    public void checkPatternAtom(PatternAtom atom) {
        var symbol = atom.getSymbol();
        if (symbol == null || symbol.eIsProxy()) {
            return;
        }
        var name = NamingUtil.getName(symbol);
        var ambiguousNames = ambiguousNamesOf(atom);
        if (!ambiguousNames.isEmpty()) {
            acceptError(
                    "Ambiguous reference '%s': it names %s; write the qualified name."
                            .formatted(name, String.join(" and ", ambiguousNames)),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    0,
                    OxstsIssueCodes.AMBIGUOUS_REFERENCE);
            return;
        }
        if (!modalityEvaluatorProvider
                .getEvaluator(atom)
                .modalityOfReference(symbol)
                .isAtMost(Modality.COMPILE_TIME)) {
            acceptError(
                    "'%s' has runtime modality: a pattern reads compile-time values only.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    0,
                    OxstsIssueCodes.EXPRESSION_MODALITY_TOO_HIGH);
            return;
        }
        if (symbol instanceof PatternDeclaration pattern && OxstsUtils.isClassMember(pattern)) {
            acceptError(
                    INVARIANT_CALLED.formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    0,
                    OxstsIssueCodes.INVALID_PATTERN_SYMBOL);
            return;
        }
        if (OxstsUtils.isTerm(atom)) {
            checkValueRead(atom, name);
        } else {
            checkRelationCall(atom, name);
        }
        if (EcoreUtil2.getContainerOfType(atom, PatternAggregation.class) != null
                && symbol instanceof FeatureDeclaration feature
                && patternTypeResolver.heldTypeOrNull(feature) instanceof PatternType type
                && type.kind() == Kind.ANY) {
            acceptError(
                    "An aggregation reads no `any`-typed feature such as '%s'.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    0,
                    OxstsIssueCodes.INVALID_PATTERN_TERM);
        }
    }

    private void checkValueRead(PatternAtom atom, String name) {
        if (!patternTypeResolver.readsAsValue(atom.getSymbol())) {
            acceptError(
                    "'%s' holds no single value: a term reads a data feature.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    0,
                    OxstsIssueCodes.INVALID_PATTERN_TERM);
            return;
        }
        if (atom.isNegated() || atom.isTransitiveClosure()) {
            acceptError(
                    "The value of '%s' is neither negated nor closed transitively.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    0,
                    OxstsIssueCodes.INVALID_PATTERN_TERM);
            return;
        }
        var arities = patternTypeResolver.aritiesOf(atom);
        if (!arities.contains(atom.getArguments().size())) {
            reportArityMismatch(atom, name, arities);
        }
    }

    private void checkRelationCall(PatternAtom atom, String name) {
        var symbol = atom.getSymbol();
        var relation = patternTypeResolver.relationColumnsOrNull(symbol);
        var arities = patternTypeResolver.aritiesOf(atom);
        if (arities.isEmpty()) {
            acceptError(
                    "'%s' is not a symbol: a pattern calls a class, a feature holding instances or one compile-time value, or a pattern."
                            .formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    0,
                    OxstsIssueCodes.INVALID_PATTERN_SYMBOL);
            return;
        }
        if (!arities.contains(atom.getArguments().size())) {
            reportArityMismatch(atom, name, arities);
            return;
        }
        var truth = patternTypeResolver.readsAsTruth(symbol, atom.getArguments().size());
        if (atom.isTransitiveClosure()
                && (truth
                        || relation.size() != 2
                        || !relation.get(0).isNode()
                        || !relation.get(1).isNode())) {
            acceptError(
                    "The transitive closure of '%s' needs a relation of two instances.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__TRANSITIVE_CLOSURE,
                    0,
                    OxstsIssueCodes.PATTERN_ARITY_MISMATCH);
        }
        if (atom.isNegated() && atom.eContainer() instanceof PatternAggregation) {
            acceptError(
                    "An aggregation aggregates the matches of a positive call.",
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__NEGATED,
                    0,
                    OxstsIssueCodes.INVALID_PATTERN_TERM);
        }
    }

    private void reportArityMismatch(PatternAtom atom, String name, List<Integer> arities) {
        var expected = String.join(
                " or ",
                arities.stream()
                        .map(arity -> {
                            return String.valueOf(arity);
                        })
                        .toList());
        acceptError(
                "'%s' takes %s argument(s), not %d."
                        .formatted(name, expected, atom.getArguments().size()),
                atom,
                OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                0,
                OxstsIssueCodes.PATTERN_ARITY_MISMATCH);
    }

    private List<String> ambiguousNamesOf(PatternAtom atom) {
        var nodes = NodeModelUtils.findNodesForFeature(atom, OxstsPackage.Literals.PATTERN_ATOM__SYMBOL);
        if (nodes.isEmpty()) {
            return List.of();
        }
        var text = linkingHelper.getCrossRefNodeAsString(nodes.getFirst(), true);
        if (text == null || text.contains("::")) {
            return List.of();
        }
        var scope = scopeProvider.getScope(atom, OxstsPackage.Literals.PATTERN_ATOM__SYMBOL);
        var candidates = new LinkedHashSet<EObject>();
        for (var description : scope.getElements(QualifiedName.create(text))) {
            candidates.add(EcoreUtil.resolve(description.getEObjectOrProxy(), atom));
        }
        var namesAFeature = candidates.stream().anyMatch(FeatureDeclaration.class::isInstance);
        var namesAMember = candidates.stream().anyMatch(candidate -> {
            return PatternSymbolScope.memberNameOrNull(candidate) != null;
        });
        if (candidates.size() < 2 || !namesAFeature || !namesAMember) {
            return List.of();
        }
        return candidates.stream()
                .map(candidate -> {
                    var memberName = PatternSymbolScope.memberNameOrNull(candidate);
                    if (memberName != null) {
                        return qualifiedNameConverter.toString(memberName);
                    }
                    return qualifiedNameProvider.getFullyQualifiedNameStringOrNull(candidate);
                })
                .toList();
    }

    @Check
    public void checkReportedPredicateTakesNoInput(PatternDeclaration pattern) {
        if (!OxstsUtils.isReported(pattern)) {
            return;
        }
        for (var input : patternClauseAnalyzer.inputsOf(pattern)) {
            acceptError(
                    "An error or a warning predicate takes no input: bind '%s' in every block."
                            .formatted(input.getName()),
                    input,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE);
        }
    }

    @Check
    public void checkMessage(PatternDeclaration pattern) {
        if (pattern.getMessage() != null && !OxstsUtils.isReported(pattern)) {
            acceptError(
                    "Only an error or a warning predicate has a message.",
                    pattern,
                    OxstsPackage.Literals.PATTERN_DECLARATION__MESSAGE,
                    0,
                    OxstsIssueCodes.UNREPORTED_PATTERN_MESSAGE);
        }
    }

    @Check
    public void checkParameters(PatternDeclaration pattern) {
        for (var parameter : pattern.getParameters()) {
            var name = parameter.getName();
            if (NamingUtil.isReservedVariableName(name)) {
                acceptError(
                        "A parameter cannot be '%s'.".formatted(name),
                        parameter,
                        OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                        0,
                        OxstsIssueCodes.INVALID_PATTERN_PARAMETER);
            }
            var typeSpecification = parameter.getTypeSpecification();
            var domain = typeSpecification.getDomain();
            if (domain == null || domain.eIsProxy()) {
                continue;
            }
            var type = patternTypeResolver.typeOrNull(domain);
            if (type == null || type.kind() == Kind.ANY || domain instanceof FeatureDeclaration) {
                acceptError(
                        "The type of parameter '%s' is a class, int, real, bool, string or an enumeration."
                                .formatted(name),
                        typeSpecification,
                        OxstsPackage.Literals.TYPE_SPECIFICATION__DOMAIN,
                        0,
                        OxstsIssueCodes.INVALID_PATTERN_PARAMETER);
            }
        }
    }

    @Check
    public void checkPatternDerivedFeature(FeatureDeclaration feature) {
        if (!OxstsUtils.isDerivedByPattern(feature)) {
            return;
        }
        if (feature.getKind() != FeatureKind.DERIVED) {
            acceptError(
                    "A pattern derives a `derived refers` only.",
                    feature,
                    OxstsPackage.Literals.FEATURE_DECLARATION__KIND,
                    0,
                    OxstsIssueCodes.INVALID_DERIVED_FEATURE);
            return;
        }
        if (feature.getOpposite() != null) {
            acceptError(
                    "A derived feature is computed from its opposite or from its pattern, not both.",
                    feature,
                    OxstsPackage.Literals.FEATURE_DECLARATION__OPPOSITE,
                    0,
                    OxstsIssueCodes.INVALID_DERIVED_FEATURE);
        }
        if (feature.getSuperset() != null) {
            acceptError(
                    "A feature derived by a pattern subsets nothing: its instances exist only after instantiation.",
                    feature,
                    OxstsPackage.Literals.FEATURE_DECLARATION__SUPERSET,
                    0,
                    OxstsIssueCodes.INVALID_DERIVED_FEATURE);
        }
        if (feature.isRedefine() || feature.getRedefined() != null) {
            acceptError(
                    "A feature derived by a pattern does not redefine another.",
                    feature,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
        var type = patternTypeResolver.typeOrNull(feature.getTypeSpecification().getDomain());
        if (type != null && !type.isNode()) {
            acceptError(
                    "A feature derived by a pattern holds instances.",
                    feature.getTypeSpecification(),
                    OxstsPackage.Literals.TYPE_SPECIFICATION__DOMAIN,
                    0,
                    OxstsIssueCodes.INVALID_DERIVED_FEATURE);
        }
    }

    @Check
    public void checkNotRedefiningAFeatureDerivedByAPattern(FeatureDeclaration feature) {
        if (!feature.isRedefine() && feature.getRedefined() == null) {
            return;
        }
        if (redefinitionHandler.getRedefinedDeclaration(feature) instanceof FeatureDeclaration redefined
                && OxstsUtils.isDerivedByPattern(redefined)) {
            acceptError(
                    "'%s' is derived by a pattern, which no feature redefines.".formatted(redefined.getName()),
                    feature,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    0,
                    OxstsIssueCodes.UNSUPPORTED_FEATURE);
        }
    }

    @Check
    public void checkLiterals(Conjunction clause) {
        if (clause.getLiterals().isEmpty()) {
            acceptError("A block holds at least one literal.", clause, OxstsIssueCodes.INVALID_PATTERN_TERM);
        }
        for (var literal : clause.getLiterals()) {
            if (!isLiteral(literal)) {
                acceptError("A literal is a call or a comparison.", literal, OxstsIssueCodes.INVALID_PATTERN_TERM);
            }
        }
    }

    private static boolean isLiteral(PatternExpression literal) {
        return literal instanceof PatternAtom || literal instanceof PatternComparison;
    }

    private static boolean isInARefusedLiteral(PatternVariableReference reference) {
        EObject literal = reference;
        while (literal.eContainer() != null && !(literal.eContainer() instanceof Conjunction)) {
            literal = literal.eContainer();
        }
        return literal instanceof PatternExpression expression && !isLiteral(expression);
    }

    @Check
    public void checkParenthesisAfterName(Conjunction clause) {
        var literals = clause.getLiterals();
        for (int i = 1; i < literals.size(); i++) {
            var name = trailingNameOrNull(literals.get(i - 1));
            var current = NodeModelUtils.findActualNodeFor(literals.get(i));
            if (name != null
                    && current != null
                    && current.getText().strip().startsWith("(")
                    && !isSeparatedBySemicolon(clause, literals.get(i - 1), current)) {
                acceptError(
                        "This line reads as a call of '%s', which the line before ends in.".formatted(name),
                        literals.get(i),
                        OxstsIssueCodes.LITERAL_READS_AS_CALL);
            }
        }
    }

    private static boolean isSeparatedBySemicolon(Conjunction clause, PatternExpression previous, INode current) {
        var previousNode = NodeModelUtils.findActualNodeFor(previous);
        if (previousNode == null) {
            return false;
        }
        for (var leaf : NodeModelUtils.findActualNodeFor(clause).getLeafNodes()) {
            if (!leaf.isHidden()
                    && leaf.getOffset() >= previousNode.getEndOffset()
                    && leaf.getEndOffset() <= current.getOffset()
                    && ";".equals(leaf.getText())) {
                return true;
            }
        }
        return false;
    }

    private static String trailingNameOrNull(PatternExpression literal) {
        var node = NodeModelUtils.findActualNodeFor(literal);
        if (node == null) {
            return null;
        }
        INode last = null;
        for (var leaf : node.getLeafNodes()) {
            if (!leaf.isHidden()) {
                last = leaf;
            }
        }
        if (last == null) {
            return null;
        }
        var owner = NodeModelUtils.findActualSemanticObjectFor(last);
        if (owner instanceof PatternVariableReference || owner instanceof ElementReference) {
            return last.getText();
        }
        return null;
    }

    @Check
    public void checkComparison(PatternComparison comparison) {
        if (!(comparison.eContainer() instanceof Conjunction clause)) {
            acceptError("A comparison is a literal of its own.", comparison, OxstsIssueCodes.INVALID_PATTERN_TERM);
            return;
        }
        if (OxstsUtils.isNothing(comparison.getLeft()) || OxstsUtils.isNothing(comparison.getRight())) {
            var tested = OxstsUtils.absenceTestedAtomOrNull(comparison);
            if (tested == null || !patternTypeResolver.readsAsValue(tested.getSymbol())) {
                acceptError(NOTHING_COMPARED_TO_DATA_FEATURE, comparison, OxstsIssueCodes.INVALID_PATTERN_TERM);
            }
            return;
        }
        var types = patternClauseAnalyzer.analyze(clause).types();
        var left = patternClauseAnalyzer.typeOrNull(comparison.getLeft(), types);
        var right = patternClauseAnalyzer.typeOrNull(comparison.getRight(), types);
        var equality = comparison.getOp() == ComparisonOp.EQ || comparison.getOp() == ComparisonOp.NOT_EQ;
        if (isSingleton(comparison.getLeft()) || isSingleton(comparison.getRight())) {
            var other = isSingleton(comparison.getLeft()) ? right : left;
            if (!equality
                    || isSingleton(comparison.getLeft()) == isSingleton(comparison.getRight())
                    || other == null
                    || !other.isNode()) {
                acceptError(SINGLETON_AS_TERM, comparison, OxstsIssueCodes.INVALID_PATTERN_TERM);
            }
            return;
        }
        if (left == null || right == null) {
            return;
        }
        if (left.isNode() || right.isNode()) {
            if (left.isNode() != right.isNode()) {
                acceptError(
                        "An instance is compared with an instance, not with a value.",
                        comparison,
                        OxstsPackage.Literals.PATTERN_COMPARISON__OP,
                        0,
                        OxstsIssueCodes.INVALID_PATTERN_TERM);
            } else if (!equality) {
                acceptError(
                        "Instances are compared with '==' and '!=' only.",
                        comparison,
                        OxstsPackage.Literals.PATTERN_COMPARISON__OP,
                        0,
                        OxstsIssueCodes.INVALID_PATTERN_TERM);
            }
            return;
        }
        if (!left.isComparableTo(right, comparison.getOp())) {
            acceptError(
                    "A value of '%s' and one of '%s' are not compared by '%s'."
                            .formatted(
                                    left.domain().getName(),
                                    right.domain().getName(),
                                    comparison.getOp().getLiteral()),
                    comparison,
                    OxstsPackage.Literals.PATTERN_COMPARISON__OP,
                    0,
                    OxstsIssueCodes.INVALID_PATTERN_TERM);
        }
    }

    @Check
    public void checkNothingIsCompared(PatternExpression expression) {
        if (OxstsUtils.isNothing(expression) && !(expression.eContainer() instanceof PatternComparison)) {
            acceptError(NOTHING_COMPARED_TO_DATA_FEATURE, expression, OxstsIssueCodes.INVALID_PATTERN_TERM);
        }
    }

    @Check
    public void checkArithmetic(PatternArithmetic arithmetic) {
        var message = "Arithmetic computes on int and real values.";
        checkNumeric(arithmetic.getLeft(), message);
        checkNumeric(arithmetic.getRight(), message);
    }

    @Check
    public void checkUnary(PatternUnary unary) {
        checkNumeric(unary.getBody(), "A sign applies to an int or a real value.");
    }

    private void checkNumeric(PatternExpression operand, String message) {
        var clause = EcoreUtil2.getContainerOfType(operand, Conjunction.class);
        if (clause == null || OxstsUtils.isNothing(operand)) {
            return;
        }
        if (isSingleton(operand)) {
            acceptError(SINGLETON_AS_TERM, operand, OxstsIssueCodes.INVALID_PATTERN_TERM);
            return;
        }
        var type = patternClauseAnalyzer.typeOrNull(
                operand, patternClauseAnalyzer.analyze(clause).types());
        if (type != null && !type.admitsNumeric()) {
            acceptError(message, operand, OxstsIssueCodes.INVALID_PATTERN_TERM);
        }
    }

    @Check
    public void checkAggregation(PatternAggregation aggregation) {
        if (aggregation.getAtom().getSymbol() instanceof PatternDeclaration callee
                && !callee.eIsProxy()
                && !patternClauseAnalyzer.inputsOf(callee).isEmpty()) {
            acceptError(
                    "An aggregation aggregates a pattern without inputs, and '%s' has inputs."
                            .formatted(callee.getName()),
                    aggregation,
                    OxstsPackage.Literals.PATTERN_AGGREGATION__ATOM,
                    0,
                    OxstsIssueCodes.INVALID_PATTERN_TERM);
        }
        var value = aggregation.getValue();
        if (aggregation.getOp() == AggregationOp.COUNT) {
            if (value != null) {
                acceptError(
                        "A count counts matches and takes no value.",
                        aggregation,
                        OxstsPackage.Literals.PATTERN_AGGREGATION__VALUE,
                        0,
                        OxstsIssueCodes.INVALID_PATTERN_TERM);
            }
            return;
        }
        if (value == null) {
            acceptError(
                    "'%s' aggregates the value after '->'."
                            .formatted(aggregation.getOp().getLiteral()),
                    aggregation,
                    OxstsPackage.Literals.PATTERN_AGGREGATION__OP,
                    0,
                    OxstsIssueCodes.INVALID_PATTERN_TERM);
            return;
        }
        checkNumeric(
                value,
                "'%s' aggregates int and real values."
                        .formatted(aggregation.getOp().getLiteral()));
        var atomVariables = new HashSet<NamedElement>();
        for (var argument : aggregation.getAtom().getArguments()) {
            atomVariables.add(argument.getVariable());
        }
        for (var reference : EcoreUtil2.eAllOfType(value, PatternVariableReference.class)) {
            if (!atomVariables.contains(reference.getVariable())) {
                acceptError(
                        "The value reads only variables of the aggregated call, not '%s'."
                                .formatted(reference.getVariable().getName()),
                        reference,
                        OxstsPackage.Literals.PATTERN_VARIABLE_REFERENCE__VARIABLE,
                        0,
                        OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE);
            }
        }
    }

    @Check
    public void checkClauseTyping(Conjunction clause) {
        var analysis = patternClauseAnalyzer.analyze(clause);
        for (var problem : analysis.problems()) {
            acceptError(problem.message(), problem.object(), OxstsIssueCodes.INVALID_PATTERN_TERM);
        }
        if (analysis.problems().isEmpty()
                && patternClauseAnalyzer.readsAny(clause)
                && patternClauseAnalyzer.variantsOf(clause).isEmpty()) {
            acceptError(
                    "No kind of value the `any` features here hold makes this block well typed.",
                    clause,
                    OxstsIssueCodes.INVALID_PATTERN_TERM);
        }
    }

    @Check
    public void checkInputArgumentsBound(Conjunction clause) {
        var bound = patternClauseAnalyzer.analyze(clause).bound();
        for (var argument : inputArgumentsOf(clause)) {
            if (!bound.contains(argument.getVariable())) {
                acceptError(
                        "'%s' gives an input of '%s', so a positive literal of this block binds it."
                                .formatted(
                                        argument.getVariable().getName(),
                                        ((PatternAtom) argument.eContainer())
                                                .getSymbol()
                                                .getName()),
                        argument,
                        OxstsPackage.Literals.PATTERN_VARIABLE_REFERENCE__VARIABLE,
                        0,
                        OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE);
            }
        }
    }

    private List<PatternVariableReference> inputArgumentsOf(Conjunction clause) {
        var arguments = new ArrayList<PatternVariableReference>();
        for (var atom : EcoreUtil2.getAllContentsOfType(clause, PatternAtom.class)) {
            arguments.addAll(patternClauseAnalyzer.inputArgumentsOf(atom));
        }
        return arguments;
    }

    @Check
    public void checkParametersBound(Conjunction clause) {
        if (clause.getLiterals().isEmpty()) {
            return;
        }
        var bound = patternClauseAnalyzer.analyze(clause).bound();
        for (var parameter : parametersOf(clause)) {
            if (!bound.contains(parameter)) {
                acceptError(
                        "Parameter '%s' is not bound by a positive literal in this block."
                                .formatted(parameter.getName()),
                        clause,
                        OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE);
            }
        }
    }

    @Check
    public void checkVariablesBound(Conjunction clause) {
        var bound = patternClauseAnalyzer.analyze(clause).bound();
        var inputArguments = new HashSet<NamedElement>();
        for (var argument : inputArgumentsOf(clause)) {
            inputArguments.add(argument.getVariable());
        }
        for (var variable : implicitVariablesOf(clause)) {
            var references = OxstsUtils.referencesTo(variable).stream()
                    .filter(reference -> {
                        return !isInARefusedLiteral(reference);
                    })
                    .toList();
            if (NamingUtil.SELF_VARIABLE_NAME.equals(variable.getName())) {
                for (var reference : references) {
                    acceptError(
                            "'self' is the holder in an invariant of a class or in a derived feature only.",
                            reference,
                            OxstsPackage.Literals.PATTERN_VARIABLE_REFERENCE__VARIABLE,
                            0,
                            OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE);
                }
            } else if (variable.eContainer() == clause
                    && !bound.contains(variable)
                    && !inputArguments.contains(variable)) {
                for (var reference : references) {
                    acceptError(
                            "Variable '%s' is not bound by a positive literal in this block."
                                    .formatted(variable.getName()),
                            reference,
                            OxstsPackage.Literals.PATTERN_VARIABLE_REFERENCE__VARIABLE,
                            0,
                            OxstsIssueCodes.UNBOUND_PATTERN_VARIABLE);
                }
            }
        }
    }

    @Check
    public void checkSingletonVariables(Conjunction clause) {
        for (var variable : implicitVariablesOf(clause)) {
            var references = OxstsUtils.referencesTo(variable);
            if (references.size() == 1
                    && !isInARefusedLiteral(references.getFirst())
                    && !variable.getName().startsWith(NamingUtil.SINGLETON_VARIABLE_NAME)) {
                acceptWarning(
                        "Variable '%s' occurs once; write '_' or '_%s' for a variable used once."
                                .formatted(variable.getName(), variable.getName()),
                        references.getFirst(),
                        OxstsPackage.Literals.PATTERN_VARIABLE_REFERENCE__VARIABLE,
                        0,
                        OxstsIssueCodes.SINGLETON_PATTERN_VARIABLE);
            }
        }
    }

    @Check
    public void checkVariableNamedAsAGlobal(Conjunction clause) {
        var scope = scopeProvider.getScope(clause, OxstsPackage.Literals.PATTERN_ATOM__SYMBOL);
        for (var variable : implicitVariablesOf(clause)) {
            var references = OxstsUtils.referencesTo(variable);
            if (NamingUtil.SELF_VARIABLE_NAME.equals(variable.getName()) || references.isEmpty()) {
                continue;
            }
            var named = scope.getSingleElement(QualifiedName.create(variable.getName()));
            if (named != null && OxstsUtils.isGlobalFeature(EcoreUtil.resolve(named.getEObjectOrProxy(), clause))) {
                acceptWarning(
                        "'%1$s' is a new variable, not the global '%1$s', which a pattern reads as '%1$s(a)'."
                                .formatted(variable.getName()),
                        references.getFirst(),
                        OxstsPackage.Literals.PATTERN_VARIABLE_REFERENCE__VARIABLE,
                        0,
                        OxstsIssueCodes.VARIABLE_NAMED_AS_GLOBAL);
            }
        }
    }

    private List<NamedElement> parametersOf(Conjunction clause) {
        return OxstsUtils.getPatternParameters(EcoreUtil2.getContainerOfType(clause, PatternDefinition.class));
    }

    private static List<PatternVariable> implicitVariablesOf(Conjunction clause) {
        return EcoreUtil2.eAllOfType(clause, PatternVariable.class).stream()
                .filter(OxstsUtils::isImplicitVariable)
                .toList();
    }

    private static boolean isSingleton(PatternExpression expression) {
        return expression instanceof PatternVariableReference reference && OxstsUtils.isSingleton(reference);
    }

    @Check
    public void checkVariableAsValue(PatternVariableReference reference) {
        var container = reference.eContainer();
        if (container instanceof PatternAtom
                || container instanceof PatternComparison
                || OxstsUtils.isSingleton(reference)) {
            return;
        }
        var clause = EcoreUtil2.getContainerOfType(reference, Conjunction.class);
        var type = patternClauseAnalyzer.analyze(clause).types().get(reference.getVariable());
        if (type != null && type.isNode()) {
            acceptError(
                    "Variable '%s' stands for an instance, not a value."
                            .formatted(reference.getVariable().getName()),
                    reference,
                    OxstsPackage.Literals.PATTERN_VARIABLE_REFERENCE__VARIABLE,
                    0,
                    OxstsIssueCodes.INVALID_PATTERN_TERM);
        }
    }

    @Check
    public void checkRecursion(PatternDefinition definition) {
        for (var atom : EcoreUtil2.getAllContentsOfType(definition, PatternAtom.class)) {
            if (atom.getSymbol() instanceof PatternDefinition called
                    && !called.eIsProxy()
                    && reaches(called, definition, new HashSet<>())) {
                acceptError(
                        "'%s' calls itself through '%s'; write the recursion as a transitive closure."
                                .formatted(
                                        definition.getName(), atom.getSymbol().getName()),
                        atom,
                        OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                        0,
                        OxstsIssueCodes.RECURSIVE_PATTERN);
            }
        }
    }

    private boolean reaches(PatternDefinition from, PatternDefinition target, Set<PatternDefinition> visited) {
        if (from == target) {
            return true;
        }
        if (!visited.add(from)) {
            return false;
        }
        for (var atom : EcoreUtil2.getAllContentsOfType(from, PatternAtom.class)) {
            if (atom.getSymbol() instanceof PatternDefinition called
                    && !called.eIsProxy()
                    && reaches(called, target, visited)) {
                return true;
            }
        }
        return false;
    }

    @Check
    public void checkPatternCall(CallSuffixExpression call) {
        if (callAnalysis.calledDeclaration(call) instanceof PatternDeclaration pattern
                && OxstsUtils.isClassMember(pattern)) {
            acceptError(
                    INVARIANT_CALLED.formatted(pattern.getName()),
                    call,
                    OxstsPackage.Literals.POSTFIX_UNARY_EXPRESSION__PRIMARY,
                    0,
                    OxstsIssueCodes.INCORRECT_CALLED_ELEMENT);
        }
    }

    @Check
    public void checkReadFeatureReadsNoPattern(PatternAtom atom) {
        if (!(atom.getSymbol() instanceof FeatureDeclaration feature) || feature.eIsProxy()) {
            return;
        }
        if (!OxstsUtils.isDerivedByPattern(feature) && readsPattern(feature, new HashSet<>())) {
            acceptError(
                    "'%s' is read by a pattern, so its value cannot depend on a pattern.".formatted(feature.getName()),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    0,
                    OxstsIssueCodes.READ_BEFORE_PATTERNS);
        }
    }

    private boolean readsPattern(FeatureDeclaration feature, Set<FeatureDeclaration> visited) {
        if (!visited.add(feature)) {
            return false;
        }
        if (OxstsUtils.isDerivedByPattern(feature)) {
            return true;
        }
        if (feature.getExpression() != null && expressionReadsPattern(feature.getExpression(), visited)) {
            return true;
        }
        if (feature.getKind() == FeatureKind.DERIVED
                && oppositeHandler.getOppositeFeature(feature) instanceof FeatureDeclaration opposite
                && readsPattern(opposite, visited)) {
            return true;
        }
        for (var candidate : featuresInResourceSetOf(feature)) {
            if (candidate != feature
                    && !OxstsUtils.isDerivedByPattern(candidate)
                    && subsetHandler.isSubsetOf(candidate, feature)
                    && readsPattern(candidate, visited)) {
                return true;
            }
        }
        return false;
    }

    private List<FeatureDeclaration> featuresInResourceSetOf(EObject context) {
        return cache.get(FEATURES_CACHE_KEY, context.eResource(), () -> {
            return OxstsUtils.getAllContentsOfType(context.eResource().getResourceSet(), FeatureDeclaration.class);
        });
    }

    private boolean expressionReadsPattern(Expression expression, Set<FeatureDeclaration> visited) {
        for (var content : EcoreUtil2.eAllOfType(expression, EObject.class)) {
            var element = switch (content) {
                case ElementReference reference -> reference.getElement();
                case NavigationSuffixExpression navigation -> navigation.getMember();
                default -> null;
            };
            if (element instanceof PatternDeclaration) {
                return true;
            }
            if (element instanceof FeatureDeclaration read && !read.eIsProxy() && readsPattern(read, visited)) {
                return true;
            }
        }
        return false;
    }

    @Check
    public void checkPatternReference(ElementReference reference) {
        if (reference.getElement() instanceof PatternDeclaration pattern
                && !(reference.eContainer() instanceof CallSuffixExpression call && call.getPrimary() == reference)) {
            acceptError(
                    "Pattern '%s' is called with its arguments.".formatted(pattern.getName()),
                    reference,
                    OxstsPackage.Literals.ELEMENT_REFERENCE__ELEMENT,
                    0,
                    OxstsIssueCodes.INCORRECT_CALLED_ELEMENT);
        }
    }

    @Check
    public void checkNavigatedPattern(NavigationSuffixExpression navigation) {
        if (navigation.getMember() instanceof PatternDeclaration pattern
                && !(navigation.eContainer() instanceof CallSuffixExpression)) {
            acceptError(
                    INVARIANT_CALLED.formatted(pattern.getName()),
                    navigation,
                    OxstsPackage.Literals.NAVIGATION_SUFFIX_EXPRESSION__MEMBER,
                    0,
                    OxstsIssueCodes.INCORRECT_CALLED_ELEMENT);
        }
    }

    @Check
    public void checkContainmentMultiplicityReadsNoPattern(DefiniteMultiplicity multiplicity) {
        if (!(multiplicity.eContainer() instanceof TypeSpecification typeSpecification
                && typeSpecification.eContainer() instanceof FeatureDeclaration holder
                && holder.getKind() == FeatureKind.CONTAINMENT)) {
            return;
        }
        var read = new ArrayList<NamedElement>();
        for (var reference : EcoreUtil2.getAllContentsOfType(multiplicity, ElementReference.class)) {
            read.add(reference.getElement());
        }
        for (var navigation : EcoreUtil2.getAllContentsOfType(multiplicity, NavigationSuffixExpression.class)) {
            read.add(navigation.getMember());
        }
        for (var element : read) {
            if (element instanceof PatternDeclaration
                    || element instanceof FeatureDeclaration feature && OxstsUtils.isDerivedByPattern(feature)) {
                acceptError(
                        "A containment's multiplicity cannot read '%s': patterns are evaluated after instantiation."
                                .formatted(element.getName()),
                        multiplicity,
                        OxstsPackage.Literals.DEFINITE_MULTIPLICITY__EXPRESSION,
                        0,
                        OxstsIssueCodes.READ_BEFORE_PATTERNS);
            }
        }
    }
}
