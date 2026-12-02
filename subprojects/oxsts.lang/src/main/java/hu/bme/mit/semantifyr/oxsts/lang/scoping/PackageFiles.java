/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.scoping;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OnResourceSetChangeEvictingCache;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.eclipse.xtext.naming.IQualifiedNameProvider;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.util.Tuples;

// a file without a package is a package of its own
public class PackageFiles {

    private static final String CACHE_KEY = "hu.bme.mit.semantifyr.oxsts.lang.scoping.PackageFiles.CACHE_KEY";

    @Inject
    private OnResourceSetChangeEvictingCache cache;

    @Inject
    private IQualifiedNameProvider qualifiedNameProvider;

    public List<OxstsModelPackage> filesOf(OxstsModelPackage file) {
        var name = qualifiedNameProvider.getFullyQualifiedName(file);
        if (name == null) {
            return List.of(file);
        }
        return filesNamed(name, file);
    }

    public List<OxstsModelPackage> filesNamed(QualifiedName name, OxstsModelPackage context) {
        return filesByName(context).getOrDefault(name, List.of());
    }

    private Map<QualifiedName, List<OxstsModelPackage>> filesByName(OxstsModelPackage context) {
        return cache.get(Tuples.create(CACHE_KEY, context.eResource().getResourceSet()), context.eResource(), () -> {
            var files = new LinkedHashMap<QualifiedName, List<OxstsModelPackage>>();
            for (var resource : List.copyOf(context.eResource().getResourceSet().getResources())) {
                if (resource.getContents().isEmpty()
                        || !(resource.getContents().getFirst() instanceof OxstsModelPackage modelPackage)) {
                    continue;
                }
                var name = qualifiedNameProvider.getFullyQualifiedName(modelPackage);
                if (name != null) {
                    files.computeIfAbsent(name, key -> new ArrayList<>()).add(modelPackage);
                }
            }
            return files;
        });
    }
}
