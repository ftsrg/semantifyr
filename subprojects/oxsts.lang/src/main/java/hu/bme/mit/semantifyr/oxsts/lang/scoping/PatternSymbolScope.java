/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.scoping;

import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.resource.EObjectDescription;
import org.eclipse.xtext.resource.IEObjectDescription;
import org.eclipse.xtext.scoping.IScope;

// the normal scope wins, so a class or pattern is never shadowed by a feature of its name
public class PatternSymbolScope implements IScope {

    private final IScope outerScope;
    private final EObject context;
    private final DomainMemberCollectionProvider domainMemberCollectionProvider;
    private final Supplier<Map<String, List<FeatureDeclaration>>> visibleFeatures;

    public PatternSymbolScope(
            IScope outerScope,
            EObject context,
            DomainMemberCollectionProvider domainMemberCollectionProvider,
            Supplier<Map<String, List<FeatureDeclaration>>> visibleFeatures) {
        this.outerScope = outerScope;
        this.context = context;
        this.domainMemberCollectionProvider = domainMemberCollectionProvider;
        this.visibleFeatures = visibleFeatures;
    }

    @Override
    public IEObjectDescription getSingleElement(QualifiedName name) {
        var element = outerScope.getSingleElement(name);
        if (element != null) {
            return element;
        }
        var features = getFeatures(name);
        if (features.isEmpty()) {
            return null;
        }
        return features.getFirst();
    }

    @Override
    public Iterable<IEObjectDescription> getElements(QualifiedName name) {
        var elements = outerScope.getElements(name);
        if (elements.iterator().hasNext()) {
            return elements;
        }
        return getFeatures(name);
    }

    @Override
    public IEObjectDescription getSingleElement(EObject object) {
        var elements = getElements(object);
        if (elements.isEmpty()) {
            return null;
        }
        return elements.getFirst();
    }

    @Override
    public List<IEObjectDescription> getElements(EObject object) {
        var elements = outerScope.getElements(object);
        if (elements.iterator().hasNext()) {
            return List.of(elements.iterator().next());
        }
        if (object instanceof FeatureDeclaration feature && feature.eContainer() instanceof ClassDeclaration owner) {
            var name = QualifiedName.create(NamingUtil.getName(owner), NamingUtil.getName(feature));
            return List.of(EObjectDescription.create(name, feature));
        }
        return List.of();
    }

    @Override
    public Iterable<IEObjectDescription> getAllElements() {
        return outerScope.getAllElements();
    }

    private List<IEObjectDescription> getFeatures(QualifiedName name) {
        if (name.getSegmentCount() > 1) {
            return getMemberFeatures(name);
        }
        var features = visibleFeatures.get().getOrDefault(name.getFirstSegment(), List.of());
        return features.stream()
                .map(feature -> EObjectDescription.create(name, feature))
                .toList();
    }

    private List<IEObjectDescription> getMemberFeatures(QualifiedName name) {
        var owner = outerScope.getSingleElement(name.skipLast(1));
        if (owner == null || !OxstsPackage.Literals.CLASS_DECLARATION.isSuperTypeOf(owner.getEClass())) {
            return List.of();
        }
        var classDeclaration = (ClassDeclaration) EcoreUtil.resolve(owner.getEObjectOrProxy(), context);
        if (classDeclaration.eIsProxy()) {
            return List.of();
        }
        var memberName = QualifiedName.create(name.getLastSegment());
        var members = domainMemberCollectionProvider
                .getMembers(classDeclaration)
                .getExportedObjects(OxstsPackage.Literals.FEATURE_DECLARATION, memberName, false)
                .iterator();
        if (!members.hasNext()) {
            return List.of();
        }
        return List.of(EObjectDescription.create(name, members.next().getEObjectOrProxy()));
    }
}
