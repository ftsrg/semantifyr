/*
 * SPDX-FileCopyrightText: 2025 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.naming;

import com.google.inject.Inject;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.naming.IQualifiedNameConverter;
import org.eclipse.xtext.naming.IQualifiedNameProvider;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.util.IResourceScopeCache;
import org.eclipse.xtext.util.Strings;
import org.eclipse.xtext.util.Tuples;

public class OxstsQualifiedNameProvider extends IQualifiedNameProvider.AbstractImpl {
    private static final String CACHE_KEY = "hu.bme.mit.semantifyr.oxsts.lang.naming.OxstsQualifiedNameProvider.FQN";

    @Inject
    private IQualifiedNameConverter converter;

    @Inject
    private IResourceScopeCache cache;

    @Override
    public QualifiedName getFullyQualifiedName(final EObject element) {
        return cache.get(Tuples.pair(element, CACHE_KEY), element.eResource(), () -> {
            return computeFullyQualifiedName(element);
        });
    }

    public String getFullyQualifiedNameString(final EObject element) {
        return converter.toString(getFullyQualifiedName(element));
    }

    public String getFullyQualifiedNameStringOrNull(final EObject element) {
        var name = getFullyQualifiedName(element);
        return name == null ? null : converter.toString(name);
    }

    protected QualifiedName computeFullyQualifiedName(EObject element) {
        var name = NamingUtil.getName(element);

        if (Strings.isEmpty(name)) {
            return null;
        }

        var qualifiedName = converter.toQualifiedName(name);

        var container = element.eContainer();
        while (container != null) {
            var parentsQualifiedName = getFullyQualifiedName(container);
            if (parentsQualifiedName != null) {
                return parentsQualifiedName.append(qualifiedName);
            }
            container = container.eContainer();
        }

        return qualifiedName;
    }
}
