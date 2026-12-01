/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternValueTypes;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParametricDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternArithmetic;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternCase;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternConstant;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternFunctionDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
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
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.eclipse.xtext.scoping.IScopeProvider;
import org.eclipse.xtext.validation.AbstractDeclarativeValidator;
import org.eclipse.xtext.validation.Check;
import org.eclipse.xtext.validation.EValidatorRegistrar;

// Refinery's rules for graph predicates
@SuppressWarnings("unused") // check functions are used by reflection
public class PatternValidator extends AbstractDeclarativeValidator {

    public static final String INVALID_PATTERN_SYMBOL = OxstsValidator.ISSUE_PREFIX + "INVALID_PATTERN_SYMBOL";
    public static final String PATTERN_ARITY_MISMATCH = OxstsValidator.ISSUE_PREFIX + "PATTERN_ARITY_MISMATCH";
    public static final String UNBOUND_PATTERN_VARIABLE = OxstsValidator.ISSUE_PREFIX + "UNBOUND_PATTERN_VARIABLE";
    public static final String SINGLETON_PATTERN_VARIABLE = OxstsValidator.ISSUE_PREFIX + "SINGLETON_PATTERN_VARIABLE";
    public static final String RECURSIVE_PATTERN = OxstsValidator.ISSUE_PREFIX + "RECURSIVE_PATTERN";
    public static final String INVALID_PATTERN_TERM = OxstsValidator.ISSUE_PREFIX + "INVALID_PATTERN_TERM";

    private static final String ANONYMOUS_VARIABLE = "_";

    @Inject
    private IScopeProvider scopeProvider;

    @Inject
    private LinkingHelper linkingHelper;

    @Inject
    private PatternValueTypes patternValueTypes;

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Override
    public void register(EValidatorRegistrar registrar) {
        // composed into OxstsValidator, which registers the package
    }

    @Override
    protected List<EPackage> getEPackages() {
        return List.of(OxstsPackage.eINSTANCE);
    }

    // a relation is called as a literal, the function of a data feature gives a value inside a term
    private record Signature(int relationArity, int functionArity) {

        private static final Signature NONE = new Signature(-1, -1);
    }

    private Signature signatureOf(EObject symbol) {
        return switch (symbol) {
            case ClassDeclaration _ -> new Signature(1, -1);
            case PatternDeclaration pattern ->
                new Signature(pattern.getParameters().size(), -1);
            case PatternFunctionDeclaration function -> signatureOf(function);
            case FeatureDeclaration feature -> signatureOf(feature);
            default -> Signature.NONE;
        };
    }

    // a function of bool values called as a literal holds where its value is true, as a bool feature does
    private Signature signatureOf(PatternFunctionDeclaration function) {
        var arity = function.getParameters().size();
        var kind = patternValueTypes.kindOrNull(function.getReturnType());
        if (kind == null) {
            return Signature.NONE;
        }
        if (kind == PatternValueTypes.Kind.BOOL) {
            return new Signature(arity, arity);
        }
        return new Signature(-1, arity);
    }

    // a global feature's holder is the universe, which no variable names
    private Signature signatureOf(FeatureDeclaration feature) {
        int holderArity;
        if (feature.eContainer() instanceof ClassDeclaration) {
            holderArity = 1;
        } else if (feature.eContainer() instanceof OxstsModelPackage) {
            holderArity = 0;
        } else {
            return Signature.NONE;
        }
        if (!OxstsUtils.isDataFeature(feature)) {
            return new Signature(holderArity + 1, -1);
        }
        var kind = patternValueTypes.kindOrNull(feature);
        if (kind == null) {
            return Signature.NONE;
        }
        if (kind == PatternValueTypes.Kind.BOOL) {
            return new Signature(holderArity, holderArity);
        }
        return new Signature(-1, holderArity);
    }

    private boolean isTerm(PatternAtom atom) {
        if (atom.eContainer() instanceof Conjunction clause) {
            return isSingleExpression(clause);
        }
        return atom.eContainingFeature() != OxstsPackage.Literals.PATTERN_AGGREGATION__ATOM;
    }

    // Refinery's `int f(x) = expression.`: one case of one literal and no value, the literal being the value
    private boolean isSingleExpression(Conjunction clause) {
        return clause.eContainer() instanceof PatternCase patternCase
                && patternCase.getValue() == null
                && patternCase.eContainer() instanceof PatternFunctionDeclaration function
                && function.getCases().size() == 1
                && clause.getLiterals().size() == 1;
    }

    @Check
    public void checkPatternAtom(PatternAtom atom) {
        var symbol = atom.getSymbol();
        if (symbol == null || symbol.eIsProxy()) {
            return;
        }
        var name = NamingUtil.getName(symbol);
        var signature = signatureOf(symbol);
        if (signature.equals(Signature.NONE)) {
            error(
                    "'%s' is not a symbol: a pattern names a class, a feature holding instances or one int, real, bool, string or enumeration value, or a pattern."
                            .formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    INVALID_PATTERN_SYMBOL);
            return;
        }
        if (isTerm(atom)) {
            checkFunctionCall(atom, name, signature);
        } else {
            checkRelationCall(atom, name, signature);
        }
    }

    private void checkFunctionCall(PatternAtom atom, String name, Signature signature) {
        if (signature.functionArity() < 0) {
            error(
                    "'%s' holds no value: a term reads a data feature.".formatted(name),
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
        checkArity(atom, name, signature.functionArity());
    }

    private void checkRelationCall(PatternAtom atom, String name, Signature signature) {
        if (signature.relationArity() < 0) {
            error(
                    "'%s' holds a value: compare it.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    INVALID_PATTERN_TERM);
            return;
        }
        if (!checkArity(atom, name, signature.relationArity())) {
            return;
        }
        if (atom.isTransitiveClosure() && signature.relationArity() != 2) {
            error(
                    "The transitive closure of '%s' needs a symbol of two parameters.".formatted(name),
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

    private boolean checkArity(PatternAtom atom, String name, int arity) {
        if (atom.getArguments().size() == arity) {
            return true;
        }
        error(
                "'%s' takes %d argument(s), not %d."
                        .formatted(name, arity, atom.getArguments().size()),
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
    public void checkParameterTypes(ParametricDeclaration pattern) {
        if (!isPatternOrFunction(pattern)) {
            return;
        }
        for (var parameter : pattern.getParameters()) {
            var typeSpecification = parameter.getTypeSpecification();
            if (typeSpecification != null) {
                var domain = typeSpecification.getDomain();
                if (domain != null && !domain.eIsProxy() && !(domain instanceof ClassDeclaration)) {
                    error(
                            "The type of parameter '%s' is not a class.".formatted(parameter.getName()),
                            typeSpecification,
                            OxstsPackage.Literals.TYPE_SPECIFICATION__DOMAIN,
                            INVALID_PATTERN_SYMBOL);
                }
            }
            if (ANONYMOUS_VARIABLE.equals(parameter.getName())) {
                error(
                        "A parameter cannot be '_'.",
                        parameter,
                        OxstsPackage.Literals.NAMED_ELEMENT__NAME,
                        UNBOUND_PATTERN_VARIABLE);
            }
        }
    }

    @Check
    public void checkFunction(PatternFunctionDeclaration function) {
        var returnType = function.getReturnType();
        if (returnType != null && !returnType.eIsProxy() && patternValueTypes.kindOrNull(returnType) == null) {
            error(
                    "A function returns an int, real, bool, string or enumeration value.",
                    function,
                    OxstsPackage.Literals.PATTERN_FUNCTION_DECLARATION__RETURN_TYPE,
                    INVALID_PATTERN_TERM);
        }
    }

    // a value reads only the variables its condition mentions, as in Refinery
    @Check
    public void checkCase(PatternCase patternCase) {
        var function = (PatternFunctionDeclaration) patternCase.eContainer();
        var value = patternCase.getValue();
        if (value == null) {
            if (!isSingleExpression(patternCase.getCondition())) {
                error("A case gives its value after '->'.", patternCase, null, INVALID_PATTERN_TERM);
                return;
            }
            value = patternCase.getCondition().getLiterals().getFirst();
        } else {
            var mentioned = new HashSet<String>();
            for (var parameter : function.getParameters()) {
                mentioned.add(parameter.getName());
            }
            for (var variable : EcoreUtil2.getAllContentsOfType(patternCase.getCondition(), PatternVariable.class)) {
                mentioned.add(variable.getVariable());
            }
            for (var variable : EcoreUtil2.getAllContentsOfType(value, PatternVariable.class)) {
                if (EcoreUtil2.getContainerOfType(variable, PatternAggregation.class) == null
                        && !mentioned.contains(variable.getVariable())) {
                    error(
                            "Variable '%s' is not bound by the condition of this case."
                                    .formatted(variable.getVariable()),
                            variable,
                            OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                            UNBOUND_PATTERN_VARIABLE);
                }
            }
        }
        var expected = function.getReturnType();
        var actual = typeOf(value);
        if (expected == null || expected.eIsProxy() || actual == null) {
            return;
        }
        var returnsReal = patternValueTypes.kindOrNull(expected) == PatternValueTypes.Kind.REAL;
        if (actual != expected && !(returnsReal && isNumeric(actual))) {
            error(
                    "Function '%s' returns '%s', not '%s'."
                            .formatted(function.getName(), NamingUtil.getName(expected), NamingUtil.getName(actual)),
                    value,
                    null,
                    INVALID_PATTERN_TERM);
        }
    }

    @Check
    public void checkLiterals(Conjunction clause) {
        if (isSingleExpression(clause)) {
            return;
        }
        for (var literal : clause.getLiterals()) {
            if (!(literal instanceof PatternAtom) && !(literal instanceof PatternComparison)) {
                error("A literal is a call or a comparison.", literal, null, INVALID_PATTERN_TERM);
            }
        }
    }

    // two variables compare as instances, every other comparison compares values
    @Check
    public void checkComparison(PatternComparison comparison) {
        if (!(comparison.eContainer() instanceof Conjunction)) {
            error("A comparison is a literal of its own.", comparison, null, INVALID_PATTERN_TERM);
            return;
        }
        if (isInstanceComparison(comparison)) {
            if (comparison.getOp() != ComparisonOp.EQ && comparison.getOp() != ComparisonOp.NOT_EQ) {
                error(
                        "Instances are compared with '==' and '!=' only.",
                        comparison,
                        OxstsPackage.Literals.PATTERN_COMPARISON__OP,
                        INVALID_PATTERN_TERM);
            }
            for (var side : List.of(comparison.getLeft(), comparison.getRight())) {
                if (ANONYMOUS_VARIABLE.equals(((PatternVariable) side).getVariable())) {
                    error(
                            "'_' cannot be compared.",
                            side,
                            OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                            UNBOUND_PATTERN_VARIABLE);
                }
            }
            return;
        }
        var left = typeOf(comparison.getLeft());
        var right = typeOf(comparison.getRight());
        if (left == null || right == null) {
            return;
        }
        var ordering = comparison.getOp() != ComparisonOp.EQ && comparison.getOp() != ComparisonOp.NOT_EQ;
        var compatible = left == right || (isNumeric(left) && isNumeric(right));
        if (!compatible || (ordering && !isNumeric(left))) {
            error(
                    "A value of '%s' and one of '%s' are not compared by '%s'."
                            .formatted(
                                    NamingUtil.getName(left),
                                    NamingUtil.getName(right),
                                    comparison.getOp().getLiteral()),
                    comparison,
                    OxstsPackage.Literals.PATTERN_COMPARISON__OP,
                    INVALID_PATTERN_TERM);
        }
    }

    private boolean isInstanceComparison(PatternComparison comparison) {
        return comparison.getLeft() instanceof PatternVariable && comparison.getRight() instanceof PatternVariable;
    }

    @Check
    public void checkVariableAsValue(PatternVariable variable) {
        var container = variable.eContainer();
        if (container instanceof PatternAtom) {
            return;
        }
        if (container instanceof PatternComparison comparison && isInstanceComparison(comparison)) {
            return;
        }
        error(
                "Variable '%s' stands for an instance, not a value.".formatted(variable.getVariable()),
                variable,
                OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                INVALID_PATTERN_TERM);
    }

    @Check
    public void checkArithmetic(PatternArithmetic arithmetic) {
        var left = typeOf(arithmetic.getLeft());
        var right = typeOf(arithmetic.getRight());
        if (left == null || right == null) {
            return;
        }
        if (!isNumeric(left) || !isNumeric(right)) {
            error(
                    "Arithmetic computes on int and real values.",
                    arithmetic,
                    OxstsPackage.Literals.PATTERN_ARITHMETIC__OP,
                    INVALID_PATTERN_TERM);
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
        var type = typeOf(value);
        if (type != null && !isNumeric(type)) {
            error(
                    "'%s' aggregates int and real values."
                            .formatted(aggregation.getAggregator().getLiteral()),
                    value,
                    null,
                    INVALID_PATTERN_TERM);
        }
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

    // the type of a value is its data type or enumeration, null when it has none and another check says so
    private DomainDeclaration typeOf(PatternExpression expression) {
        return switch (expression) {
            case PatternConstant _ -> builtinSymbolResolver.intDatatype(expression);
            case PatternAtom atom -> typeOf(atom);
            case PatternArithmetic arithmetic -> typeOf(arithmetic);
            case PatternAggregation aggregation -> typeOf(aggregation);
            case PatternComparison _ -> builtinSymbolResolver.boolDatatype(expression);
            default -> null;
        };
    }

    private DomainDeclaration typeOf(PatternAtom atom) {
        if (atom.getSymbol() instanceof PatternFunctionDeclaration function
                && !function.eIsProxy()
                && patternValueTypes.kindOrNull(function.getReturnType()) != null) {
            return function.getReturnType();
        }
        if (atom.getSymbol() instanceof FeatureDeclaration feature
                && !feature.eIsProxy()
                && OxstsUtils.isDataFeature(feature)
                && patternValueTypes.kindOrNull(feature) != null) {
            return feature.getTypeSpecification().getDomain();
        }
        return null;
    }

    private DomainDeclaration typeOf(PatternArithmetic arithmetic) {
        var left = typeOf(arithmetic.getLeft());
        var right = typeOf(arithmetic.getRight());
        if (left == null || right == null || !isNumeric(left) || !isNumeric(right)) {
            return null;
        }
        if (left == right) {
            return left;
        }
        return builtinSymbolResolver.realDatatype(arithmetic);
    }

    private DomainDeclaration typeOf(PatternAggregation aggregation) {
        if (aggregation.getAggregator() == PatternAggregator.COUNT) {
            return builtinSymbolResolver.intDatatype(aggregation);
        }
        if (aggregation.getValue() == null) {
            return null;
        }
        return typeOf(aggregation.getValue());
    }

    private boolean isNumeric(DomainDeclaration type) {
        var kind = patternValueTypes.kindOrNull(type);
        return kind == PatternValueTypes.Kind.INT || kind == PatternValueTypes.Kind.REAL;
    }

    // a positive call binds its variables, and so does a data feature read in a comparison; an equality of instances
    // passes a binding on
    @Check
    public void checkVariableBinding(Conjunction clause) {
        var pattern = EcoreUtil2.getContainerOfType(clause, ParametricDeclaration.class);
        var parameters = new HashSet<String>();
        var bound = new HashSet<String>();
        for (var parameter : pattern.getParameters()) {
            parameters.add(parameter.getName());
            if (parameter.getTypeSpecification() != null) {
                bound.add(parameter.getName());
            }
        }
        for (var literal : clause.getLiterals()) {
            if (literal instanceof PatternAtom atom && !atom.isNegated()) {
                bindArguments(atom, bound);
            }
            if (literal instanceof PatternComparison || isSingleExpression(clause)) {
                for (var atom : EcoreUtil2.getAllContentsOfType(literal, PatternAtom.class)) {
                    if (EcoreUtil2.getContainerOfType(atom, PatternAggregation.class) == null) {
                        bindArguments(atom, bound);
                    }
                }
            }
        }
        bindThroughEqualities(clause, bound);

        for (var parameter : pattern.getParameters()) {
            if (!bound.contains(parameter.getName())) {
                error(
                        "Parameter '%s' is not bound by a positive literal in this clause."
                                .formatted(parameter.getName()),
                        clause,
                        null,
                        UNBOUND_PATTERN_VARIABLE);
            }
        }

        for (var entry : occurrencesOf(clause).entrySet()) {
            var name = entry.getKey();
            if (bound.contains(name) || parameters.contains(name)) {
                continue;
            }
            var quantifiers = new LinkedHashSet<EObject>();
            for (var variable : entry.getValue()) {
                quantifiers.add(quantifierOf(variable));
            }
            var quantifier = quantifiers.iterator().next();
            var quantified = quantifiers.size() == 1
                    && (quantifier instanceof PatternAggregation
                            || (quantifier instanceof PatternAtom atom && atom.isNegated()));
            if (!quantified) {
                for (var variable : entry.getValue()) {
                    error(
                            "Variable '%s' is not bound by a positive literal in this clause.".formatted(name),
                            variable,
                            OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                            UNBOUND_PATTERN_VARIABLE);
                }
            }
        }
    }

    private void bindArguments(PatternAtom atom, Set<String> bound) {
        for (var argument : atom.getArguments()) {
            bound.add(argument.getVariable());
        }
    }

    // a variable inside an aggregation is quantified by it, any other by the literal it stands in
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

    private void bindThroughEqualities(Conjunction clause, Set<String> bound) {
        var changed = true;
        while (changed) {
            changed = false;
            for (var literal : clause.getLiterals()) {
                if (literal instanceof PatternComparison comparison
                        && isInstanceComparison(comparison)
                        && comparison.getOp() == ComparisonOp.EQ) {
                    var left = ((PatternVariable) comparison.getLeft()).getVariable();
                    var right = ((PatternVariable) comparison.getRight()).getVariable();
                    if (bound.contains(left) && bound.add(right)) {
                        changed = true;
                    }
                    if (bound.contains(right) && bound.add(left)) {
                        changed = true;
                    }
                }
            }
        }
    }

    @Check
    public void checkSingletonVariables(Conjunction clause) {
        var pattern = EcoreUtil2.getContainerOfType(clause, ParametricDeclaration.class);
        var parameters = new HashSet<String>();
        for (var parameter : pattern.getParameters()) {
            parameters.add(parameter.getName());
        }
        var occurrences = occurrencesOf(clause);
        if (clause.eContainer() instanceof PatternCase patternCase && patternCase.getValue() != null) {
            for (var variable : EcoreUtil2.getAllContentsOfType(patternCase.getValue(), PatternVariable.class)) {
                occurrences
                        .computeIfAbsent(variable.getVariable(), name -> new ArrayList<>())
                        .add(variable);
            }
        }
        for (var entry : occurrences.entrySet()) {
            var name = entry.getKey();
            if (entry.getValue().size() == 1 && !parameters.contains(name) && !name.startsWith(ANONYMOUS_VARIABLE)) {
                warning(
                        "Variable '%s' occurs once; write '_' or '_%s' for a variable used once.".formatted(name, name),
                        entry.getValue().getFirst(),
                        OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                        SINGLETON_PATTERN_VARIABLE);
            }
        }
    }

    // every '_' is a variable of its own, so it is never among the occurrences
    private Map<String, List<PatternVariable>> occurrencesOf(Conjunction clause) {
        var occurrences = new LinkedHashMap<String, List<PatternVariable>>();
        for (var variable : EcoreUtil2.getAllContentsOfType(clause, PatternVariable.class)) {
            if (!ANONYMOUS_VARIABLE.equals(variable.getVariable())) {
                occurrences
                        .computeIfAbsent(variable.getVariable(), name -> new ArrayList<>())
                        .add(variable);
            }
        }
        return occurrences;
    }

    @Check
    public void checkRecursion(ParametricDeclaration pattern) {
        if (!isPatternOrFunction(pattern)) {
            return;
        }
        for (var atom : EcoreUtil2.getAllContentsOfType(pattern, PatternAtom.class)) {
            if (atom.getSymbol() instanceof ParametricDeclaration called
                    && isPatternOrFunction(called)
                    && reaches(called, pattern, new HashSet<>())) {
                error(
                        "'%s' calls itself through '%s'; write the recursion as a transitive closure."
                                .formatted(pattern.getName(), called.getName()),
                        atom,
                        OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                        RECURSIVE_PATTERN);
            }
        }
    }

    private boolean isPatternOrFunction(EObject symbol) {
        return symbol instanceof PatternDeclaration || symbol instanceof PatternFunctionDeclaration;
    }

    private boolean reaches(
            ParametricDeclaration from, ParametricDeclaration target, Set<ParametricDeclaration> visited) {
        if (from == target) {
            return true;
        }
        if (!visited.add(from)) {
            return false;
        }
        for (var atom : EcoreUtil2.getAllContentsOfType(from, PatternAtom.class)) {
            if (atom.getSymbol() instanceof ParametricDeclaration called
                    && isPatternOrFunction(called)
                    && !called.eIsProxy()
                    && reaches(called, target, visited)) {
                return true;
            }
        }
        return false;
    }
}
