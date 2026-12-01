/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.validation;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternCount;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternEquality;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternLiteral;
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

    private static final String ANONYMOUS_VARIABLE = "_";

    @Inject
    private IScopeProvider scopeProvider;

    @Inject
    private LinkingHelper linkingHelper;

    @Override
    public void register(EValidatorRegistrar registrar) {
        // composed into OxstsValidator, which registers the package
    }

    @Override
    protected List<EPackage> getEPackages() {
        return List.of(OxstsPackage.eINSTANCE);
    }

    @Check
    public void checkPatternSymbol(PatternAtom atom) {
        var symbol = atom.getSymbol();
        if (symbol == null || symbol.eIsProxy()) {
            return;
        }
        var name = NamingUtil.getName(symbol);
        var arity = arityOf(symbol);
        if (arity < 0) {
            error(
                    "'%s' is not a symbol: a pattern names a class, a class's feature holding instances, or a pattern."
                            .formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    INVALID_PATTERN_SYMBOL);
            return;
        }
        if (atom.getArguments().size() != arity) {
            error(
                    "'%s' takes %d argument(s), not %d."
                            .formatted(name, arity, atom.getArguments().size()),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                    PATTERN_ARITY_MISMATCH);
            return;
        }
        if (atom.isTransitiveClosure() && arity != 2) {
            error(
                    "The transitive closure of '%s' needs a symbol of two parameters.".formatted(name),
                    atom,
                    OxstsPackage.Literals.PATTERN_ATOM__TRANSITIVE_CLOSURE,
                    PATTERN_ARITY_MISMATCH);
        }
    }

    // a class is unary, a feature binary, from its holder to the instances it holds
    private int arityOf(EObject symbol) {
        return switch (symbol) {
            case ClassDeclaration _ -> 1;
            case FeatureDeclaration feature
            when feature.eContainer() instanceof ClassDeclaration && !OxstsUtils.isDataFeature(feature) -> 2;
            case PatternDeclaration pattern -> pattern.getParameters().size();
            default -> -1;
        };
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
    public void checkParameterTypes(PatternDeclaration pattern) {
        for (var parameter : pattern.getParameters()) {
            var typeSpecification = parameter.getTypeSpecification();
            if (typeSpecification == null) {
                continue;
            }
            var domain = typeSpecification.getDomain();
            if (domain != null && !domain.eIsProxy() && !(domain instanceof ClassDeclaration)) {
                error(
                        "The type of parameter '%s' is not a class.".formatted(parameter.getName()),
                        typeSpecification,
                        OxstsPackage.Literals.TYPE_SPECIFICATION__DOMAIN,
                        INVALID_PATTERN_SYMBOL);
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
    public void checkCountedCall(PatternCount count) {
        if (count.getAtom().isNegated()) {
            error(
                    "A count counts the matches of a positive call.",
                    count.getAtom(),
                    OxstsPackage.Literals.PATTERN_ATOM__NEGATED,
                    INVALID_PATTERN_SYMBOL);
        }
    }

    // a variable a positive call binds is bound in the whole clause; one an equality ties to a bound one is bound too
    @Check
    public void checkVariableBinding(Conjunction clause) {
        var pattern = EcoreUtil2.getContainerOfType(clause, PatternDeclaration.class);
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
                for (var argument : atom.getArguments()) {
                    bound.add(argument.getVariable());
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

        var occurrences = occurrencesOf(clause);
        for (var entry : occurrences.entrySet()) {
            var name = entry.getKey();
            var literals = new LinkedHashSet<PatternLiteral>();
            for (var variable : entry.getValue()) {
                literals.add(literalOf(variable));
            }
            if (bound.contains(name) || parameters.contains(name)) {
                continue;
            }
            var quantified = literals.size() == 1 && !(literals.iterator().next() instanceof PatternEquality);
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

        for (var literal : clause.getLiterals()) {
            if (literal instanceof PatternEquality equality) {
                for (var side : List.of(equality.getLeft(), equality.getRight())) {
                    if (ANONYMOUS_VARIABLE.equals(side.getVariable())) {
                        error(
                                "'_' cannot be compared.",
                                side,
                                OxstsPackage.Literals.PATTERN_VARIABLE__VARIABLE,
                                UNBOUND_PATTERN_VARIABLE);
                    }
                }
            }
        }
    }

    private void bindThroughEqualities(Conjunction clause, Set<String> bound) {
        var changed = true;
        while (changed) {
            changed = false;
            for (var literal : clause.getLiterals()) {
                if (literal instanceof PatternEquality equality && !equality.isNegated()) {
                    var left = equality.getLeft().getVariable();
                    var right = equality.getRight().getVariable();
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
        var pattern = EcoreUtil2.getContainerOfType(clause, PatternDeclaration.class);
        var parameters = new HashSet<String>();
        for (var parameter : pattern.getParameters()) {
            parameters.add(parameter.getName());
        }
        for (var entry : occurrencesOf(clause).entrySet()) {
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

    private PatternLiteral literalOf(PatternVariable variable) {
        var literal = EcoreUtil2.getContainerOfType(variable, PatternLiteral.class);
        if (literal instanceof PatternAtom && literal.eContainer() instanceof PatternCount count) {
            return count;
        }
        return literal;
    }

    @Check
    public void checkRecursion(PatternDeclaration pattern) {
        for (var atom : EcoreUtil2.getAllContentsOfType(pattern, PatternAtom.class)) {
            if (atom.getSymbol() instanceof PatternDeclaration called && reaches(called, pattern, new HashSet<>())) {
                error(
                        "Pattern '%s' calls itself through '%s'; write the recursion as a transitive closure."
                                .formatted(pattern.getName(), called.getName()),
                        atom,
                        OxstsPackage.Literals.PATTERN_ATOM__SYMBOL,
                        RECURSIVE_PATTERN);
            }
        }
    }

    private boolean reaches(PatternDeclaration from, PatternDeclaration target, Set<PatternDeclaration> visited) {
        if (from == target) {
            return true;
        }
        if (!visited.add(from)) {
            return false;
        }
        for (var atom : EcoreUtil2.getAllContentsOfType(from, PatternAtom.class)) {
            if (atom.getSymbol() instanceof PatternDeclaration called
                    && !called.eIsProxy()
                    && reaches(called, target, visited)) {
                return true;
            }
        }
        return false;
    }
}
