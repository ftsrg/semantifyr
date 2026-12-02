/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.emf.ecore.EObject;

// what a pattern's variables, parameters and symbols stand for: an instance or one compile-time value
public class PatternTypes {

    public static final String SELF = "self";

    public enum Kind {
        NODE,
        INT,
        REAL,
        BOOL,
        STRING,
        ENUM,
        ANY,
    }

    // a node's domain is its class, an enumeration value's its enumeration, any other value's its data type
    public record PatternType(Kind kind, DomainDeclaration domain) {

        public boolean isNode() {
            return kind == Kind.NODE;
        }

        public boolean isNumeric() {
            return kind == Kind.INT || kind == Kind.REAL;
        }
    }

    public record Parameter(String name, PatternType type) {}

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Inject
    private MultiplicityRangeEvaluator multiplicityRangeEvaluator;

    public PatternType typeOrNull(DomainDeclaration domain) {
        if (domain == null || domain.eIsProxy()) {
            return null;
        }
        return switch (domain) {
            case ClassDeclaration classDeclaration -> new PatternType(Kind.NODE, classDeclaration);
            case FeatureDeclaration feature -> typeOrNull(feature.getTypeSpecification().getDomain());
            case EnumDeclaration enumDeclaration -> new PatternType(Kind.ENUM, enumDeclaration);
            default -> dataTypeOrNull(domain);
        };
    }

    private PatternType dataTypeOrNull(DomainDeclaration domain) {
        if (domain == builtinSymbolResolver.intDatatype(domain)) {
            return new PatternType(Kind.INT, domain);
        }
        if (domain == builtinSymbolResolver.realDatatype(domain)) {
            return new PatternType(Kind.REAL, domain);
        }
        if (domain == builtinSymbolResolver.boolDatatype(domain)) {
            return new PatternType(Kind.BOOL, domain);
        }
        if (domain == builtinSymbolResolver.stringDatatype(domain)) {
            return new PatternType(Kind.STRING, domain);
        }
        if (domain == builtinSymbolResolver.anyDatatype(domain)) {
            return new PatternType(Kind.ANY, domain);
        }
        return null;
    }

    public PatternType intType(EObject context) {
        return new PatternType(Kind.INT, builtinSymbolResolver.intDatatype(context));
    }

    public PatternType realType(EObject context) {
        return new PatternType(Kind.REAL, builtinSymbolResolver.realDatatype(context));
    }

    public PatternType boolType(EObject context) {
        return new PatternType(Kind.BOOL, builtinSymbolResolver.boolDatatype(context));
    }

    public PatternType stringType(EObject context) {
        return new PatternType(Kind.STRING, builtinSymbolResolver.stringDatatype(context));
    }

    // a data feature holds one value: one of several has no single value to compare
    public PatternType valueTypeOrNull(FeatureDeclaration feature) {
        var typeSpecification = feature.getTypeSpecification();
        if (typeSpecification == null) {
            return null;
        }
        var type = typeOrNull(typeSpecification.getDomain());
        if (type == null || type.isNode()) {
            return type;
        }
        try {
            if (multiplicityRangeEvaluator.evaluate(typeSpecification).getUpperBound() > 1) {
                return null;
            }
        } catch (EvaluationFailureException _) {
            return null;
        }
        return type;
    }

    public boolean isGlobal(FeatureDeclaration feature) {
        return feature.eContainer() instanceof OxstsModelPackage;
    }

    public boolean isDataFeature(FeatureDeclaration feature) {
        var type = valueTypeOrNull(feature);
        return type != null && !type.isNode();
    }

    // the holder of a class's feature is an instance of the class, a global feature's the universe no variable names
    public List<PatternType> holderTypes(FeatureDeclaration feature) {
        if (feature.eContainer() instanceof ClassDeclaration owner) {
            return List.of(new PatternType(Kind.NODE, owner));
        }
        return List.of();
    }

    // the symbols a call names as a relation, with the types of their columns; null for no relation
    public List<PatternType> relationOrNull(NamedElement symbol) {
        return switch (symbol) {
            case ClassDeclaration classDeclaration -> List.of(new PatternType(Kind.NODE, classDeclaration));
            case PatternDeclaration pattern when !isClassMember(pattern) -> parameterTypes(pattern);
            case FeatureDeclaration feature when isHeld(feature) -> {
                var value = valueTypeOrNull(feature);
                if (value == null) {
                    yield null;
                }
                var columns = new ArrayList<>(holderTypes(feature));
                columns.add(value);
                yield columns;
            }
            default -> null;
        };
    }

    // a data feature is called as a term with its holder only, a bool or any one also as a literal holding where it is true
    public List<PatternType> holderOfValueOrNull(NamedElement symbol) {
        if (symbol instanceof FeatureDeclaration feature && isHeld(feature) && isDataFeature(feature)) {
            return holderTypes(feature);
        }
        return null;
    }

    public boolean isTruthLiteral(NamedElement symbol, int arity) {
        if (!(symbol instanceof FeatureDeclaration feature) || !isHeld(feature)) {
            return false;
        }
        var value = valueTypeOrNull(feature);
        return value != null
                && (value.kind() == Kind.BOOL || value.kind() == Kind.ANY)
                && holderTypes(feature).size() == arity;
    }

    // a feature of a class or a global one; a feature of a nested block has no holder a pattern names
    private boolean isHeld(FeatureDeclaration feature) {
        return feature.eContainer() instanceof ClassDeclaration || feature.eContainer() instanceof OxstsModelPackage;
    }

    public boolean isClassMember(PatternDeclaration pattern) {
        return pattern.eContainer() instanceof ClassDeclaration;
    }

    // a class's error predicate takes `self` first, a derived feature `self` and the feature's name
    public List<Parameter> parametersOf(PatternDefinition definition) {
        var parameters = new ArrayList<Parameter>();
        if (definition instanceof FeatureDeclaration feature) {
            if (feature.eContainer() instanceof ClassDeclaration owner) {
                parameters.add(new Parameter(SELF, new PatternType(Kind.NODE, owner)));
            }
            parameters.add(new Parameter(feature.getName(), typeOrNull(feature.getTypeSpecification().getDomain())));
            return parameters;
        }
        var pattern = (PatternDeclaration) definition;
        if (pattern.eContainer() instanceof ClassDeclaration owner) {
            parameters.add(new Parameter(SELF, new PatternType(Kind.NODE, owner)));
        }
        for (var parameter : pattern.getParameters()) {
            parameters.add(new Parameter(parameter.getName(), parameterTypeOrNull(parameter)));
        }
        return parameters;
    }

    public List<PatternType> parameterTypes(PatternDefinition definition) {
        return parametersOf(definition).stream().map(Parameter::type).toList();
    }

    public PatternType parameterTypeOrNull(ParameterDeclaration parameter) {
        var typeSpecification = parameter.getTypeSpecification();
        if (typeSpecification == null) {
            return null;
        }
        return typeOrNull(typeSpecification.getDomain());
    }

    public boolean isPatternDerivedFeature(FeatureDeclaration feature) {
        return feature.getKind() == FeatureKind.DERIVED && !feature.getBodies().isEmpty();
    }
}
