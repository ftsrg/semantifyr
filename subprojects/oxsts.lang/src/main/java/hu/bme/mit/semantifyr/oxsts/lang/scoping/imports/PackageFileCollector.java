/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.scoping.imports;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.naming.IQualifiedNameProvider;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.scoping.IGlobalScopeProvider;

public class PackageFileCollector {

    @Inject
    private ImportCollector importCollector;

    @Inject
    private IGlobalScopeProvider globalScopeProvider;

    @Inject
    private IQualifiedNameProvider qualifiedNameProvider;

    public Set<OxstsModelPackage> withImports(Collection<OxstsModelPackage> roots) {
        var reached = new LinkedHashSet<OxstsModelPackage>();
        var queue = new ArrayDeque<>(roots);
        while (!queue.isEmpty()) {
            var file = queue.removeFirst();
            if (!reached.add(file)) {
                continue;
            }
            for (var importEntry : importCollector.getDirectImports(file.eResource())) {
                queue.addAll(filesNamed(importEntry.packageName(), file));
            }
        }
        return reached;
    }

    public List<OxstsModelPackage> packageFilesOf(OxstsModelPackage file) {
        var name = qualifiedNameProvider.getFullyQualifiedName(file);
        if (name == null) {
            return List.of(file);
        }
        return filesNamed(name, file);
    }

    private List<OxstsModelPackage> filesNamed(QualifiedName name, OxstsModelPackage context) {
        var scope = globalScopeProvider.getScope(
                context.eResource(), OxstsPackage.Literals.IMPORT_STATEMENT__IMPORTED_PACKAGE, null);
        var files = new ArrayList<OxstsModelPackage>();
        for (var description : scope.getElements(name)) {
            if (EcoreUtil.resolve(description.getEObjectOrProxy(), context) instanceof OxstsModelPackage file
                    && !file.eIsProxy()
                    && !files.contains(file)) {
                files.add(file);
            }
        }
        return files;
    }
}
