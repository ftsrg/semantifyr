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
import org.eclipse.xtext.util.Tuples;

public class SubsetHandler {
    private static final String CACHE_KEY = "hu.bme.mit.semantifyr.oxsts.lang.semantics.SubsetHandler.CACHE_KEY";

    @Inject
    private OnResourceSetChangeEvictingCache cache;

    @Inject
    private RedefinitionHandler redefinitionHandler;

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    public FeatureDeclaration getSubsetFeature(FeatureDeclaration feature) {
        return cache.get(Tuples.create(CACHE_KEY, feature), feature.eResource(), () -> computeSubsetFeature(feature));
    }

    protected FeatureDeclaration computeSubsetFeature(FeatureDeclaration feature) {
        var superSet = feature.getSuperset();

        if (superSet != null) {
            if (superSet.eIsProxy()) {
                return null;
            }
            return superSet;
        }

        if (redefinitionHandler.getRedefinedDeclaration(feature) instanceof FeatureDeclaration redefinedFeature) {
            return getSubsetFeature(redefinedFeature);
        }

        return implicitSupersetOrNull(feature);
    }

    // a redefinition holds the instances of the feature it redefines
    public boolean isSubsetOf(FeatureDeclaration feature, FeatureDeclaration superset) {
        if (feature == superset) {
            return true;
        }
        if (redefinitionHandler.getRedefinedDeclaration(feature) instanceof FeatureDeclaration redefined
                && isSubsetOf(redefined, superset)) {
            return true;
        }
        var next = getSubsetFeature(feature);
        return next != null && isSubsetOf(next, superset);
    }

    // a global containment's instance has no holder
    public FeatureDeclaration implicitSupersetOrNull(FeatureDeclaration feature) {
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
