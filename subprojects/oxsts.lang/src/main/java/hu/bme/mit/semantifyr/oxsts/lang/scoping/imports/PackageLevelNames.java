/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.scoping.imports;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.resource.ResourceDescriptionProvider;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.selectables.TrimPrefixSelectable;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Declaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import org.eclipse.emf.ecore.EReference;
import org.eclipse.emf.ecore.resource.Resource;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.naming.IQualifiedNameProvider;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.resource.ISelectable;
import org.eclipse.xtext.scoping.IGlobalScopeProvider;
import org.eclipse.xtext.scoping.impl.ScopeBasedSelectable;

// The names a package-level reference sees, besides the global index: its file, its own package and its imports.
public class PackageLevelNames {

    public record ImportSelectables(List<ISelectable> implicitImports, List<ISelectable> explicitImports) {}

    @Inject
    private IGlobalScopeProvider globalScopeProvider;

    @Inject
    private IQualifiedNameProvider qualifiedNameProvider;

    @Inject
    private ImportCollector importCollector;

    @Inject
    private PackageSelectableProvider packageSelectableProvider;

    @Inject
    private ResourceDescriptionProvider resourceDescriptionProvider;

    // a package does not import itself
    public ImportSelectables importSelectables(Resource resource, ISelectable index, QualifiedName packageName) {
        var implicitImports = new ArrayList<ISelectable>();
        var explicitImports = new ArrayList<ISelectable>();
        for (var importEntry : importCollector.getDirectImports(resource)) {
            if (importEntry.packageName().equals(packageName)) {
                continue;
            }
            var importSelectable = new TrimPrefixSelectable(index, importEntry.packageName());
            if (importEntry.isImplicit()) {
                implicitImports.add(importSelectable);
            } else {
                explicitImports.add(importSelectable);
            }
        }
        return new ImportSelectables(implicitImports, explicitImports);
    }

    public ISelectable ownPackageSelectable(ISelectable index, QualifiedName packageName) {
        return new TrimPrefixSelectable(index, packageName);
    }

    // a named package and every explicit import compete for a simple name, an unnamed package's own declarations win
    public Set<QualifiedName> candidates(OxstsModelPackage modelPackage, EReference reference, QualifiedName name) {
        var resource = modelPackage.eResource();
        var index = new ScopeBasedSelectable(globalScopeProvider.getScope(resource, reference, null));
        var packageName = qualifiedNameProvider.getFullyQualifiedName(modelPackage);
        var selectables = new ArrayList<ISelectable>();
        if (packageName != null) {
            selectables.add(packageSelectableProvider.getFileSelectable(modelPackage));
            selectables.add(ownPackageSelectable(index, packageName));
        }
        selectables.addAll(importSelectables(resource, index, packageName).explicitImports());
        var candidates = new LinkedHashSet<QualifiedName>();
        for (var selectable : selectables) {
            for (var description : selectable.getExportedObjects(reference.getEReferenceType(), name, false)) {
                var candidate = EcoreUtil.resolve(description.getEObjectOrProxy(), modelPackage);
                candidates.add(qualifiedNameProvider.getFullyQualifiedName(candidate));
            }
        }
        return candidates;
    }

    // outside its own file a name of the package resolves to the first file of the resource set declaring it
    public Resource earlierDeclaringResource(Declaration declaration) {
        var qualifiedName = qualifiedNameProvider.getFullyQualifiedName(declaration);
        if (qualifiedName == null) {
            return null;
        }
        var resource = declaration.eResource();
        for (var other : List.copyOf(resource.getResourceSet().getResources())) {
            if (other == resource) {
                return null;
            }
            var description = resourceDescriptionProvider.getResourceDescription(other);
            if (description != null
                    && description
                            .getExportedObjects(OxstsPackage.Literals.DECLARATION, qualifiedName, false)
                            .iterator()
                            .hasNext()) {
                return other;
            }
        }
        return null;
    }
}
