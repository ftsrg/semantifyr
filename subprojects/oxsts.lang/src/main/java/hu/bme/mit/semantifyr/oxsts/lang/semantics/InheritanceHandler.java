/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OnResourceSetChangeEvictingCache;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.*;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import org.eclipse.xtext.util.Tuples;

public class InheritanceHandler {
    private static final String BASE_CACHE_KEY = "hu.bme.mit.semantifyr.oxsts.lang.semantics.InheritanceHandler";
    private static final String SUPER_CACHE_KEY = BASE_CACHE_KEY + ".SUPER_CACHE_KEY";
    private static final String TRANSITIVE_SUPER_CACHE_KEY = BASE_CACHE_KEY + ".TRANSITIVE_SUPER_CACHE_KEY";

    @Inject
    private OnResourceSetChangeEvictingCache cache;

    @Inject
    protected RedefinitionHandler redefinitionHandler;

    @Inject
    protected SubsetHandler subsetHandler;

    @Inject
    protected BuiltinSymbolResolver builtinSymbolResolver;

    public List<? extends DomainDeclaration> getSuperDomains(DomainDeclaration declaration) {
        return cache.get(
                Tuples.create(SUPER_CACHE_KEY, declaration),
                declaration.eResource(),
                () -> computeSuperDomains(declaration));
    }

    public boolean isSubDomainOf(DomainDeclaration domain, DomainDeclaration superDomain) {
        return domain == superDomain || getTransitiveSuperDomains(domain).contains(superDomain);
    }

    public List<? extends DomainDeclaration> getTransitiveSuperDomains(DomainDeclaration declaration) {
        return cache.get(
                Tuples.create(TRANSITIVE_SUPER_CACHE_KEY, declaration),
                declaration.eResource(),
                () -> computeTransitiveSuperDomains(declaration));
    }

    protected List<? extends DomainDeclaration> computeSuperDomains(DomainDeclaration domainDeclaration) {
        return switch (domainDeclaration) {
            case FeatureDeclaration domain -> computeSuperDomains(domain);
            case ClassDeclaration domain -> computeSuperDomains(domain);
            case RecordDeclaration _ -> List.of();
            case DataTypeDeclaration _ -> List.of();
            case EnumDeclaration _ -> List.of();
            case InlinedOxsts _ -> List.of();
            default -> throw new IllegalStateException("Unexpected value: " + domainDeclaration);
        };
    }

    protected List<? extends DomainDeclaration> computeSuperDomains(ClassDeclaration classDeclaration) {
        if (classDeclaration.getSuperTypes().isEmpty()) {
            if (builtinSymbolResolver.isAnythingClass(classDeclaration)) {
                return List.of();
            }

            return List.of(builtinSymbolResolver.anythingClass(classDeclaration));
        }

        return classDeclaration.getSuperTypes().stream()
                .filter(k -> !k.eIsProxy())
                .toList();
    }

    protected List<? extends DomainDeclaration> computeSuperDomains(FeatureDeclaration featureDeclaration) {
        var superDomains = new ArrayList<DomainDeclaration>();

        var typeSpecification = featureDeclaration.getTypeSpecification();
        if (typeSpecification == null) {
            return superDomains;
        }

        var domain = typeSpecification.getDomain();
        if (domain != null) {
            if (!domain.eIsProxy()) {
                superDomains.add(domain);
            }
        }

        //        var redefined = redefinitionHandler.getRedefinedDeclaration(featureDeclaration);
        //        if (redefined != null) {
        //            superDomains.add(redefined);
        //        }

        //        for (var decl : superSetHandler.getSuperSetFeatures(featureDeclaration)) {
        //            superDomains.add(decl);
        //        }

        return superDomains;
    }

    protected List<? extends DomainDeclaration> computeTransitiveSuperDomains(DomainDeclaration domainDeclaration) {
        var foundSuperDomains = new HashSet<DomainDeclaration>();

        var superDomains = getSuperDomains(domainDeclaration);

        for (var superDomain : superDomains) {
            if (foundSuperDomains.add(superDomain)) {
                // cached transitive super domains
                var localTransitiveSuperDomains = getTransitiveSuperDomains(superDomain);
                foundSuperDomains.addAll(localTransitiveSuperDomains);
            }
        }

        return foundSuperDomains.stream().toList();
    }
}
