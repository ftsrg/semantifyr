/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OnResourceSetChangeEvictingCache;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.xtext.util.Tuples;

public class SubsetHandler {
    private static final String CACHE_KEY = "hu.bme.mit.semantifyr.oxsts.lang.semantics.SubsetHandler.CACHE_KEY";

    private static final String CHAIN_CACHE_KEY =
            "hu.bme.mit.semantifyr.oxsts.lang.semantics.SubsetHandler.CHAIN_CACHE_KEY";

    @Inject
    private OnResourceSetChangeEvictingCache cache;

    @Inject
    private RedefinitionHandler redefinitionHandler;

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    public List<FeatureDeclaration> getSupersets(FeatureDeclaration feature) {
        return cache.get(Tuples.create(CACHE_KEY, feature), feature.eResource(), () -> {
            return computeSupersets(feature);
        });
    }

    protected List<FeatureDeclaration> computeSupersets(FeatureDeclaration feature) {
        var supersets = new ArrayList<FeatureDeclaration>();
        var declared = feature.getSuperset();
        if (declared != null && !declared.eIsProxy()) {
            supersets.add(declared);
        }
        if (redefinitionHandler.getRedefinedDeclaration(feature) instanceof FeatureDeclaration redefined) {
            for (var superset : getSupersets(redefined)) {
                if (!supersets.contains(superset)) {
                    supersets.add(superset);
                }
            }
            return supersets;
        }
        var children = childrenSupersetOrNull(feature);
        if (children != null
                && supersets.stream().noneMatch(superset -> {
                    return isSubsetOf(superset, children);
                })) {
            supersets.add(children);
        }
        return supersets;
    }

    public Set<FeatureDeclaration> getSubsetChain(FeatureDeclaration feature) {
        return cache.get(Tuples.create(CHAIN_CACHE_KEY, feature), feature.eResource(), () -> {
            var chain = new LinkedHashSet<FeatureDeclaration>();
            collectSubsetChain(feature, chain);
            return chain;
        });
    }

    private void collectSubsetChain(FeatureDeclaration feature, Set<FeatureDeclaration> chain) {
        if (!chain.add(feature)) {
            return;
        }
        if (redefinitionHandler.getRedefinedDeclaration(feature) instanceof FeatureDeclaration redefined) {
            collectSubsetChain(redefined, chain);
        }
        for (var superset : getSupersets(feature)) {
            collectSubsetChain(superset, chain);
        }
    }

    public boolean isSubsetOf(FeatureDeclaration feature, FeatureDeclaration superset) {
        return getSubsetChain(feature).contains(superset);
    }

    private FeatureDeclaration childrenSupersetOrNull(FeatureDeclaration feature) {
        if (feature.getKind() != FeatureKind.CONTAINMENT
                || !(feature.eContainer() instanceof ClassDeclaration
                        || feature.eContainer() instanceof FeatureDeclaration)) {
            return null;
        }
        var children = builtinSymbolResolver.anythingChildren(feature);
        if (children == feature) {
            return null;
        }
        return children;
    }
}
