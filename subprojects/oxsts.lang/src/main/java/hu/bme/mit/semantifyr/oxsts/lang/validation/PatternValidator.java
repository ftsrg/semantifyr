/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauses;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes.Kind;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypes.PatternType;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.RedefinitionHandler;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.ExpressionModalityEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.modality.Modality;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternUnary;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PropertyDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TransitionDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.EPackage;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.linking.impl.LinkingHelper;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.nodemodel.INode;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.scoping.IScopeProvider;
import org.eclipse.xtext.validation.AbstractDeclarativeValidator;
import org.eclipse.xtext.validation.Check;
import org.eclipse.xtext.validation.EValidatorRegistrar;

@SuppressWarnings("unused") // check functions are used by reflection
public class PatternValidator extends AbstractDeclarativeValidator {

    public static final String INVALID_PATTERN_SYMBOL = OxstsValidator.ISSUE_PREFIX + "INVALID_PATTERN_SYMBOL";
    public static final String PATTERN_ARITY_MISMATCH = OxstsValidator.ISSUE_PREFIX + "PATTERN_ARITY_MISMATCH";
    public static final String UNBOUND_PATTERN_VARIABLE = OxstsValidator.ISSUE_PREFIX + "UNBOUND_PATTERN_VARIABLE";
    public static final String SINGLETON_PATTERN_VARIABLE = OxstsValidator.ISSUE_PREFIX + "SINGLETON_PATTERN_VARIABLE";
    public static final String RECURSIVE_PATTERN = OxstsValidator.ISSUE_PREFIX + "RECURSIVE_PATTERN";
    public static final String INVALID_PATTERN_TERM = OxstsValidator.ISSUE_PREFIX + "INVALID_PATTERN_TERM";
    public static final String INVALID_DERIVED_FEATURE = OxstsValidator.ISSUE_PREFIX + "INVALID_DERIVED_FEATURE";
    public static final String READ_BEFORE_PATTERNS = OxstsValidator.ISSUE_PREFIX + "READ_BEFORE_PATTERNS";
    public static final String LITERAL_READS_AS_CALL = OxstsValidator.ISSUE_PREFIX + "LITERAL_READS_AS_CALL";

    private static final String ANONYMOUS = PatternClauses.ANONYMOUS;

    @Inject
    private IScopeProvider scopeProvider;

    @Inject
    private LinkingHelper linkingHelper;

    @Inject
    private PatternTypes patternTypes;

    @Inject
    private PatternClauses patternClauses;

    @Inject
    private ExpressionModalityEvaluatorProvider modalityEvaluatorProvider;

    @Inject
    private RedefinitionHandler redefinitionHandler;

    @Override
    public void register(EValidatorRegistrar registrar) {
        // composed into OxstsValidator, which registers the package
    }

    @Override
    protected List<EPackage> getEPackages() {
        return List.of(OxstsPackage.eINSTANCE);
    }

    @Check
    public void checkPatternAtom(PatternAtom atom) {
        var symbol = atom.getSymbol();
        if (symbol == null || symbol.eIsProxy()) {
            return;
        }
        var name = NamingUtil.getName(symbol);
        if (symbol instanceof VariableDeclaration
                || symbol instanceof TransitionDeclaration
                || symbol instanceof PropertyDeclaration) {
            error(
                    "'%s' has runtime modality: a pattern reads compile-time values only.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    OxstsValidator.EXPRESSION_MODALITY_TOO_HIGH);
            return;
        }
        if (symbol instanceof PatternDeclaration pattern && patternTypes.isClassMember(pattern)) {
            error(
                    "'%s' is an error predicate of a class, which is evaluated, not called.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    INVALID_PATTERN_SYMBOL);
            return;
        }
        if (PatternClauses.isTerm(atom)) {
            checkValueRead(atom, name);
        } else {
            checkRelationCall(atom, name);
        }
        if (EcoreUtil2.getContainerOfType(atom, PatternAggregation.class) != null
                && symbol instanceof FeatureDeclaration feature
                && patternTypes.valueTypeOrNull(feature) instanceof PatternType type
                && type.kind() == Kind.ANY) {
            error(
                    "An aggregation reads no `any`-typed feature such as '%s'.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    INVALID_PATTERN_TERM);
        }
    }

    private void checkValueRead(PatternAtom atom, String name) {
        var holder = patternTypes.holderOfValueOrNull(atom.getSymbol());
        if (holder == null) {
            error(
                    "'%s' holds no single value: a term reads a data feature.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    INVALID_PATTERN_TERM);
            return;
        }
        if (atom.isNegated() || atom.isTransitiveClosure()) {
            error(
                    "The value of '%s' is neither negated nor closed transitively.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    INVALID_PATTERN_TERM);
            return;
        }
        checkArity(atom, name, List.of(holder.size()));
    }

    private void checkRelationCall(PatternAtom atom, String name) {
        var symbol = atom.getSymbol();
        var relation = patternTypes.relationOrNull(symbol);
        var holder = patternTypes.holderOfValueOrNull(symbol);
        var arities = new ArrayList<Integer>();
        if (holder != null && patternTypes.isTruthLiteral(symbol, holder.size())) {
            arities.add(holder.size());
        }
        if (relation != null) {
            arities.add(relation.size());
        }
        if (arities.isEmpty()) {
            error(
                    "'%s' is not a symbol: a pattern calls a class, a feature holding instances or one compile-time value, or a pattern."
                            .formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    INVALID_PATTERN_SYMBOL);
            return;
        }
        if (!checkArity(atom, name, arities)) {
            return;
        }
        var truth = patternTypes.isTruthLiteral(symbol, atom.getArguments().size());
        if (atom.isTransitiveClosure()
                && (truth
                        || relation.size() != 2
                        || !relation.get(0).isNode()
                        || !relation.get(1).isNode())) {
            error(
                    "The transitive closure of '%s' needs a relation of two instances.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__TRANSITIVE_CLOSURE,
                    PATTERN_ARITY_MISMATCH);
        }
        if (atom.isNegated() && atom.eContainer() instanceof PatternAggregation) {
            error(
                    "An aggregation aggregates the matches of a positive call.",
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__NEGATED,
                    INVALID_PATTERN_TERM);
        }
    }

    private boolean checkArity(PatternAtom atom, String name, List<Integer> arities) {
        if (arities.contains(atom.getArguments().size())) {
            return true;
        }
        var expected = String.join(" or ", arities.stream().map(String::valueOf).toList());
        error(
                "'%s' takes %s argument(s), not %d."
                        .formatted(name, expected, atom.getArguments().size()),
                atom,
                OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                PATTERN_ARITY_MISMATCH);
        return false;
    }

    @Check
    public void checkAmbiguousFeature(PatternAtom atom) {
        if (!(atom.getSymbol() instanceof FeatureDeclaration)
                || atom.getSymbol().eIsProxy()) {
            return;
        }
        var nodes = NodeModelUtils.findNodesForFeature(atom, OxstsPackage.Literals.PATTERN_ATOM__SYMBOL);
        if (nodes.isEmpty()) {
            return;
        }
        var text = linkingHelper.getCrossRefNodeAsString(nodes.getFirst(), true);
        if (text == null || text.contains("::")) {
            return;
        }
        var scope = scopeProvider.getScope(atom, OxstsPackage.Literals.PATTERN_ATOM__SYMBOL);
        var candidates = new LinkedHashSet<String>();
        for (var description : scope.getElements(QualifiedName.create(text))) {
            if (description.getEObjectOrProxy() instanceof FeatureDeclaration feature
                    && feature.eContainer() instanceof ClassDeclaration owner) {
                candidates.add(NamingUtil.getName(owner) + "::" + text);
            }
        }
        if (candidates.size() > 1) {
            error(
                    "Ambiguous reference '%s': it names the features %s; write the qualified name."
                            .formatted(text, String.join(" and ", candidates)),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    OxstsValidator.AMBIGUOUS_REFERENCE);
        }
    }

    @Check
    public void checkErrorPredicateTakesNoInput(PatternDeclaration pattern) {
        if (!pattern.isError()) {
            return;
        }
        for (var input : patternClauses.inputsOf(pattern)) {
            var parameter = pattern.getParameters().stream()
                    .filter(candidate -> {
                        return candidate.getName().equals(input);
                    })
                    .findFirst()
                    .orElseThrow();
            error(
                    "An error predicate takes no input: bind '%s' in every block.".formatted(input),
                    parameter,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    UNBOUND_PATTERN_VARIABLE);
        }
    }

    @Check
    public void checkParameters(PatternDeclaration pattern) {
        for (var parameter : pattern.getParameters()) {
            var name = parameter.getName();
            if (ANONYMOUS.equals(name) || PatternTypes.SELF.equals(name)) {
                error(
                        "A parameter cannot be '%s'.".formatted(name),
                        parameter,
                        OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                        UNBOUND_PATTERN_VARIABLE);
            }
            var typeSpecification = parameter.getTypeSpecification();
            var domain = typeSpecification.getDomain();
            if (domain == null || domain.eIsProxy()) {
                continue;
            }
            var type = patternTypes.typeOrNull(domain);
            if (type == null || type.kind() == Kind.ANY) {
                error(
                        "The type of parameter '%s' is a class, int, real, bool, string or an enumeration."
                                .formatted(name),
                        typeSpecification,
                        OxstsPackage.Literals.TYPE_SPECIFICATION__DOMAIN,
                        INVALID_PATTERN_SYMBOL);
            }
        }
    }

    @Check
    public void checkPatternDerivedFeature(FeatureDeclaration feature) {
        if (feature.getBodies().isEmpty()) {
            return;
        }
        if (feature.getKind() != FeatureKind.DERIVED) {
            error(
                    "A pattern derives a `derived refers` only.",
                    feature,
                    OxstsPackage.Literals.FEATURE_DECLARATION__KIND,
                    INVALID_DERIVED_FEATURE);
            return;
        }
        if (feature.getOpposite() != null) {
            error(
                    "A derived feature is computed from its opposite or from its pattern, not both.",
                    feature,
                    OxstsPackage.Literals.FEATURE_DECLARATION__OPPOSITE,
                    INVALID_DERIVED_FEATURE);
        }
        if (feature.getSuperset() != null) {
            error(
                    "A feature derived by a pattern subsets nothing: its instances exist only after instantiation.",
                    feature,
                    OxstsPackage.Literals.FEATURE_DECLARATION__SUPERSET,
                    INVALID_DERIVED_FEATURE);
        }
        if (feature.isRedefine() || feature.getRedefined() != null) {
            error(
                    "A feature derived by a pattern does not redefine another.",
                    feature,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    OxstsValidator.UNSUPPORTED_FEATURE);
        }
        var type = patternTypes.typeOrNull(feature.getTypeSpecification().getDomain());
        if (type != null && !type.isNode()) {
            error(
                    "A feature derived by a pattern holds instances.",
                    feature.getTypeSpecification(),
                    OxstsPackage.Literals.TYPE_SPECIFICATION__DOMAIN,
                    INVALID_DERIVED_FEATURE);
        }
    }

    @Check
    public void checkNotRedefiningAFeatureDerivedByAPattern(FeatureDeclaration feature) {
        if (!feature.isRedefine() && feature.getRedefined() == null) {
            return;
        }
        if (redefinitionHandler.getRedefinedDeclaration(feature) instanceof FeatureDeclaration redefined
                && !redefined.getBodies().isEmpty()) {
            error(
                    "'%s' is derived by a pattern, which no feature redefines.".formatted(redefined.getName()),
                    feature,
                    OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                    OxstsValidator.UNSUPPORTED_FEATURE);
        }
    }

    @Check
    public void checkLiterals(Conjunction clause) {
        for (var literal : clause.getLiterals()) {
            if (!(literal instanceof PatternAtom) && !(literal instanceof PatternComparison)) {
                error("A literal is a call or a comparison.", literal, null, INVALID_PATTERN_TERM);
            }
        }
    }

    // the parser reads `(` after a name as a call when it can, so a block never starts a literal there
    @Check
    public void checkParenthesisAfterName(Conjunction clause) {
        var literals = clause.getLiterals();
        for (int i = 1; i < literals.size(); i++) {
            var name = trailingNameOf(literals.get(i - 1));
            var current = NodeModelUtils.findActualNodeFor(literals.get(i));
            if (name != null && current != null && current.getText().strip().startsWith("(")) {
                error(
                        "This line reads as a call of '%s', which the line before ends in.".formatted(name),
                        literals.get(i),
                        null,
                        LITERAL_READS_AS_CALL);
            }
        }
    }

    private static String trailingNameOf(PatternExpression literal) {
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
        if (owner instanceof PatternVariable || owner instanceof ElementReference) {
            return last.getText();
        }
        return null;
    }

    @Check
    public void checkComparison(PatternComparison comparison) {
        if (!(comparison.eContainer() instanceof Conjunction clause)) {
            error("A comparison is a literal of its own.", comparison, null, INVALID_PATTERN_TERM);
            return;
        }
        if (PatternClauses.isNothing(comparison.getLeft()) || PatternClauses.isNothing(comparison.getRight())) {
            var tested = PatternClauses.absenceTestOrNull(comparison);
            if (tested == null || patternTypes.holderOfValueOrNull(tested.getSymbol()) == null) {
                error(
                        "'nothing' is compared with '==' or '!=' to the value of a data feature only.",
                        comparison,
                        null,
                        INVALID_PATTERN_TERM);
            }
            return;
        }
        var types = patternClauses.analyze(clause).types();
        var left = patternClauses.typeOf(comparison.getLeft(), types);
        var right = patternClauses.typeOf(comparison.getRight(), types);
        if (left == null || right == null) {
            return;
        }
        var equality = comparison.getOp() == ComparisonOp.EQ || comparison.getOp() == ComparisonOp.NOT_EQ;
        // an instance against a value is the variable's error
        if (left.isNode() || right.isNode()) {
            if (left.isNode() && right.isNode() && !equality) {
                error(
                        "Instances are compared with '==' and '!=' only.",
                        comparison,
                        OxstsPackage.Literals.PATTERN_COMPARISON__OP,
                        INVALID_PATTERN_TERM);
            }
            return;
        }
        if (!isComparable(left, right) || !equality && !(isNumeric(left) && isNumeric(right))) {
            error(
                    "A value of '%s' and one of '%s' are not compared by '%s'."
                            .formatted(
                                    left.domain().getName(),
                                    right.domain().getName(),
                                    comparison.getOp().getLiteral()),
                    comparison,
                    OxstsPackage.Literals.PATTERN_COMPARISON__OP,
                    INVALID_PATTERN_TERM);
        }
    }

    private static boolean isNumeric(PatternType type) {
        return type.isNumeric() || type.kind() == Kind.ANY;
    }

    private static boolean isComparable(PatternType left, PatternType right) {
        if (left.kind() == Kind.ANY || right.kind() == Kind.ANY) {
            return true;
        }
        if (left.isNumeric() && right.isNumeric()) {
            return true;
        }
        return left.kind() == right.kind() && (left.kind() != Kind.ENUM || left.domain() == right.domain());
    }

    @Check
    public void checkNothing(PatternExpression expression) {
        if (PatternClauses.isNothing(expression) && !(expression.eContainer() instanceof PatternComparison)) {
            error(
                    "'nothing' is compared with '==' or '!=' to the value of a data feature only.",
                    expression,
                    null,
                    INVALID_PATTERN_TERM);
        }
    }

    @Check
    public void checkArithmetic(PatternArithmetic arithmetic) {
        checkNumeric(arithmetic.getLeft(), "Arithmetic computes on int and real values.");
        checkNumeric(arithmetic.getRight(), "Arithmetic computes on int and real values.");
    }

    @Check
    public void checkUnary(PatternUnary unary) {
        checkNumeric(unary.getBody(), "A sign applies to an int or a real value.");
    }

    private void checkNumeric(PatternExpression operand, String message) {
        var clause = EcoreUtil2.getContainerOfType(operand, Conjunction.class);
        if (clause == null || PatternClauses.isNothing(operand)) {
            return;
        }
        var type = patternClauses.typeOf(operand, patternClauses.analyze(clause).types());
        if (type != null && !isNumeric(type)) {
            error(message, operand, null, INVALID_PATTERN_TERM);
        }
    }

    @Check
    public void checkAggregation(PatternAggregation aggregation) {
        var value = aggregation.getValue();
        if (aggregation.getAggregator() == PatternAggregator.COUNT) {
            if (value != null) {
                error(
                        "A count counts matches and takes no value.",
                        aggregation,
                        OxstsPackage.Literals.PATTERN_AGGREGATION__VALUE,
                        INVALID_PATTERN_TERM);
            }
            return;
        }
        if (value == null) {
            error(
                    "'%s' aggregates the value after '->'."
                            .formatted(aggregation.getAggregator().getLiteral()),
                    aggregation,
                    OxstsPackage.Literals.PATTERN_AGGREGATION__AGGREGATOR,
                    INVALID_PATTERN_TERM);
            return;
        }
        checkNumeric(
                value,
                "'%s' aggregates int and real values."
                        .formatted(aggregation.getAggregator().getLiteral()));
        var atomVariables = new HashSet<String>();
        for (var argument : aggregation.getAtom().getArguments()) {
            atomVariables.add(argument.getVariable());
        }
        for (var variable : EcoreUtil2.getAllContentsOfType(value, PatternVariable.class)) {
            if (!atomVariables.contains(variable.getVariable())) {
                error(
                        "The value reads only variables of the aggregated call, not '%s'."
                                .formatted(variable.getVariable()),
                        variable,
                        OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                        UNBOUND_PATTERN_VARIABLE);
            }
        }
    }

    @Check
    public void checkClause(Conjunction clause) {
        var definition = PatternClauses.definitionOf(clause);
        var analysis = patternClauses.analyze(clause);
        for (var problem : analysis.problems()) {
            error(problem.message(), problem.object(), null, INVALID_PATTERN_TERM);
        }
        var parameters = new LinkedHashMap<String, PatternType>();
        for (var parameter : patternTypes.parametersOf(definition)) {
            parameters.put(parameter.name(), parameter.type());
        }
        var bound = analysis.bound();
        var inputArguments = new HashSet<String>();
        for (var atom : EcoreUtil2.getAllContentsOfType(clause, PatternAtom.class)) {
            for (var argument : patternClauses.inputArgumentsOf(atom)) {
                inputArguments.add(argument.getVariable());
                if (!bound.contains(argument.getVariable())) {
                    error(
                            "'%s' gives an input of '%s', so a positive literal of this block binds it."
                                    .formatted(
                                            argument.getVariable(),
                                            atom.getSymbol().getName()),
                            argument,
                            OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                            UNBOUND_PATTERN_VARIABLE);
                }
            }
        }
        for (var parameter : parameters.keySet()) {
            if (!bound.contains(parameter)) {
                error(
                        "Parameter '%s' is not bound by a positive literal in this block.".formatted(parameter),
                        clause,
                        null,
                        UNBOUND_PATTERN_VARIABLE);
            }
        }
        var occurrences = occurrencesOf(clause);
        for (var entry : occurrences.entrySet()) {
            var name = entry.getKey();
            if (PatternTypes.SELF.equals(name) && !parameters.containsKey(name)) {
                for (var variable : entry.getValue()) {
                    error(
                            "'self' is the holder in the error predicate of a class or in a derived feature only.",
                            variable,
                            OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                            UNBOUND_PATTERN_VARIABLE);
                }
                continue;
            }
            if (bound.contains(name) || parameters.containsKey(name) || inputArguments.contains(name)) {
                continue;
            }
            var quantifiers = new LinkedHashSet<EObject>();
            for (var variable : entry.getValue()) {
                quantifiers.add(quantifierOf(variable));
            }
            var quantifier = quantifiers.iterator().next();
            var quantified = quantifiers.size() == 1
                    && (quantifier instanceof PatternAggregation
                            || quantifier instanceof PatternAtom atom && atom.isNegated()
                            || quantifier instanceof PatternComparison comparison
                                    && comparison.getOp() == ComparisonOp.EQ
                                    && PatternClauses.absenceTestOrNull(comparison) != null);
            if (!quantified) {
                for (var variable : entry.getValue()) {
                    error(
                            "Variable '%s' is not bound by a positive literal in this block.".formatted(name),
                            variable,
                            OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                            UNBOUND_PATTERN_VARIABLE);
                }
            }
        }
        for (var entry : occurrences.entrySet()) {
            var name = entry.getKey();
            if (entry.getValue().size() == 1 && !parameters.containsKey(name) && !name.startsWith(ANONYMOUS)) {
                warning(
                        "Variable '%s' occurs once; write '_' or '_%s' for a variable used once.".formatted(name, name),
                        entry.getValue().getFirst(),
                        OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                        SINGLETON_PATTERN_VARIABLE);
            }
        }
    }

    private EObject quantifierOf(PatternVariable variable) {
        var aggregation = EcoreUtil2.getContainerOfType(variable, PatternAggregation.class);
        if (aggregation != null) {
            return aggregation;
        }
        EObject current = variable;
        while (!(current.eContainer() instanceof Conjunction)) {
            current = current.eContainer();
        }
        return current;
    }

    // every '_' is a variable of its own, so it is never among the occurrences
    private Map<String, List<PatternVariable>> occurrencesOf(Conjunction clause) {
        var occurrences = new LinkedHashMap<String, List<PatternVariable>>();
        for (var variable : EcoreUtil2.getAllContentsOfType(clause, PatternVariable.class)) {
            if (!ANONYMOUS.equals(variable.getVariable())) {
                occurrences
                        .computeIfAbsent(variable.getVariable(), name -> new ArrayList<>())
                        .add(variable);
            }
        }
        return occurrences;
    }

    @Check
    public void checkVariableAsValue(PatternVariable variable) {
        var container = variable.eContainer();
        if (container instanceof PatternAtom || ANONYMOUS.equals(variable.getVariable())) {
            return;
        }
        var clause = EcoreUtil2.getContainerOfType(variable, Conjunction.class);
        var type = patternClauses.analyze(clause).types().get(variable.getVariable());
        var instanceEquality = container instanceof PatternComparison comparison
                && comparison.getLeft() instanceof PatternVariable
                && comparison.getRight() instanceof PatternVariable;
        if (type != null && type.isNode() && !instanceEquality) {
            error(
                    "Variable '%s' stands for an instance, not a value.".formatted(variable.getVariable()),
                    variable,
                    OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                    INVALID_PATTERN_TERM);
        }
    }

    @Check
    public void checkRecursion(PatternDefinition definition) {
        for (var atom : EcoreUtil2.getAllContentsOfType(definition, PatternAtom.class)) {
            if (atom.getSymbol() instanceof PatternDefinition called
                    && !called.eIsProxy()
                    && reaches(called, definition, new HashSet<>())) {
                error(
                        "'%s' calls itself through '%s'; write the recursion as a transitive closure."
                                .formatted(
                                        ((NamedElement) definition).getName(),
                                        atom.getSymbol().getName()),
                        atom,
                        OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                        RECURSIVE_PATTERN);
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
        if (!(calledOrNull(call) instanceof PatternDeclaration pattern)) {
            return;
        }
        if (patternTypes.isClassMember(pattern)) {
            error(
                    "'%s' is an error predicate of a class, which is evaluated, not called."
                            .formatted(pattern.getName()),
                    call,
                    OxstsPackage.Literals.POSTFIX_UNARY_EXPRESSION__PRIMARY,
                    OxstsValidator.INCORRECT_CALLED_ELEMENT);
            return;
        }
        for (var argument : call.getArguments()) {
            var expression = argument.getExpression();
            if (expression == null || hasUnresolvedReference(expression)) {
                continue;
            }
            var modality = modalityEvaluatorProvider.evaluate(expression);
            if (!modality.isAtMost(Modality.COMPILE_TIME)) {
                error(
                        "The argument of a pattern call must be evaluable at compile time (got modality %s)."
                                .formatted(modality),
                        argument.getExpression(),
                        null,
                        OxstsValidator.EXPRESSION_MODALITY_TOO_HIGH);
            }
        }
    }

    // the linker reports an unresolved reference, which the modality evaluator reads as runtime
    private static boolean hasUnresolvedReference(Expression expression) {
        for (var content : EcoreUtil2.eAllOfType(expression, EObject.class)) {
            if (content instanceof ElementReference reference
                    && (reference.getElement() == null || reference.getElement().eIsProxy())) {
                return true;
            }
            if (content instanceof NavigationSuffixExpression navigation
                    && (navigation.getMember() == null || navigation.getMember().eIsProxy())) {
                return true;
            }
        }
        return false;
    }

    private static NamedElement calledOrNull(CallSuffixExpression call) {
        return switch (call.getPrimary()) {
            case ElementReference reference -> reference.getElement();
            case NavigationSuffixExpression navigation -> navigation.getMember();
            default -> null;
        };
    }

    @Check
    public void checkPatternReference(ElementReference reference) {
        if (reference.getElement() instanceof PatternDeclaration pattern
                && !(reference.eContainer() instanceof CallSuffixExpression call && call.getPrimary() == reference)) {
            error(
                    "Pattern '%s' is called with its arguments.".formatted(pattern.getName()),
                    reference,
                    OxstsPackage.Literals.ELEMENT_REFERENCE__ELEMENT,
                    OxstsValidator.INCORRECT_CALLED_ELEMENT);
        }
    }

    // instantiation evaluates multiplicities, and nothing a pattern computes exists before the patterns are evaluated
    @Check
    public void checkMultiplicityReadsNoPattern(DefiniteMultiplicity multiplicity) {
        var read = new ArrayList<NamedElement>();
        for (var reference : EcoreUtil2.getAllContentsOfType(multiplicity, ElementReference.class)) {
            read.add(reference.getElement());
        }
        for (var navigation : EcoreUtil2.getAllContentsOfType(multiplicity, NavigationSuffixExpression.class)) {
            read.add(navigation.getMember());
        }
        for (var element : read) {
            if (element instanceof PatternDeclaration
                    || element instanceof FeatureDeclaration feature
                            && !feature.getBodies().isEmpty()) {
                error(
                        "A multiplicity cannot read '%s': patterns are evaluated after instantiation."
                                .formatted(element.getName()),
                        multiplicity,
                        OxstsPackage.Literals.DEFINITE_MULTIPLICITY__EXPRESSION,
                        READ_BEFORE_PATTERNS);
            }
        }
    }
}
