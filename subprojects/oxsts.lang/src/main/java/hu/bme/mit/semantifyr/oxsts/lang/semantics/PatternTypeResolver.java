/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType.Kind;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDefinition;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TypeSpecification;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.eclipse.emf.ecore.EObject;

public class PatternTypeResolver {

    public record Parameter(NamedElement variable, PatternType type) {}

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
            case FeatureDeclaration feature ->
                typeOrNull(feature.getTypeSpecification().getDomain());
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

    public PatternType heldTypeOrNull(FeatureDeclaration feature) {
        var typeSpecification = feature.getTypeSpecification();
        if (typeSpecification == null) {
            return null;
        }
        var type = typeOrNull(typeSpecification.getDomain());
        if (type == null || type.isNode() || holdsAtMostOneValue(typeSpecification)) {
            return type;
        }
        return null;
    }

    private boolean holdsAtMostOneValue(TypeSpecification typeSpecification) {
        var range = multiplicityRangeEvaluator.evaluateOrNull(typeSpecification);
        return range != null && range.getUpperBound() <= 1;
    }

    public boolean holdsValue(FeatureDeclaration feature) {
        var type = heldTypeOrNull(feature);
        return type != null && !type.isNode();
    }

    public PatternType holderTypeOrNull(PatternDefinition definition) {
        return switch (definition.eContainer()) {
            case ClassDeclaration owner -> new PatternType(Kind.NODE, owner);
            case FeatureDeclaration owner -> new PatternType(Kind.NODE, owner);
            case null, default -> null;
        };
    }

    public int holderArityOf(FeatureDeclaration feature) {
        return holderTypeOrNull(feature) == null ? 0 : 1;
    }

    public List<PatternType> relationColumnsOrNull(NamedElement symbol) {
        return switch (symbol) {
            case ClassDeclaration classDeclaration -> List.of(new PatternType(Kind.NODE, classDeclaration));
            case PatternDeclaration pattern when !OxstsUtils.isClassMember(pattern) -> parameterTypes(pattern);
            case FeatureDeclaration feature
            when hasNamedHolder(feature) -> {
                var value = heldTypeOrNull(feature);
                if (value == null) {
                    yield null;
                }
                yield Stream.concat(Stream.ofNullable(holderTypeOrNull(feature)), Stream.of(value))
                        .toList();
            }
            default -> null;
        };
    }

    public List<Integer> aritiesOf(PatternAtom atom) {
        var symbol = atom.getSymbol();
        if (OxstsUtils.isTerm(atom)) {
            return readsAsValue(symbol) ? List.of(holderArityOf((FeatureDeclaration) symbol)) : List.of();
        }
        var arities = new ArrayList<Integer>();
        if (symbol instanceof FeatureDeclaration feature && readsAsTruth(feature, holderArityOf(feature))) {
            arities.add(holderArityOf(feature));
        }
        var relation = relationColumnsOrNull(symbol);
        if (relation != null) {
            arities.add(relation.size());
        }
        return arities;
    }

    public boolean readsAsValue(NamedElement symbol) {
        return symbol instanceof FeatureDeclaration feature && hasNamedHolder(feature) && holdsValue(feature);
    }

    public boolean readsAsTruth(NamedElement symbol, int arity) {
        if (!(symbol instanceof FeatureDeclaration feature) || !hasNamedHolder(feature)) {
            return false;
        }
        var value = heldTypeOrNull(feature);
        return value != null
                && (value.kind() == Kind.BOOL || value.kind() == Kind.ANY)
                && holderArityOf(feature) == arity;
    }

    private boolean hasNamedHolder(FeatureDeclaration feature) {
        return holderTypeOrNull(feature) != null || OxstsUtils.isGlobalFeature(feature);
    }

    public List<Parameter> parametersOf(PatternDefinition definition) {
        return OxstsUtils.getPatternParameters(definition).stream()
                .map(parameter -> {
                    return new Parameter(parameter, parameterTypeOrNull(parameter));
                })
                .toList();
    }

    private PatternType parameterTypeOrNull(NamedElement parameter) {
        return switch (parameter) {
            case ParameterDeclaration declaration
            when declaration.getTypeSpecification() != null ->
                typeOrNull(declaration.getTypeSpecification().getDomain());
            case FeatureDeclaration feature -> typeOrNull(feature);
            case PatternVariable self
            when OxstsUtils.isSelfVariable(self) -> holderTypeOrNull((PatternDefinition) self.eContainer());
            default -> null;
        };
    }

    private List<PatternType> parameterTypes(PatternDefinition definition) {
        return parametersOf(definition).stream().map(Parameter::type).toList();
    }
}
