/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.scoping;

import com.google.common.collect.Iterables;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Declaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.naming.IQualifiedNameProvider;
import org.eclipse.xtext.naming.QualifiedName;
import org.eclipse.xtext.resource.EObjectDescription;
import org.eclipse.xtext.resource.IEObjectDescription;
import org.eclipse.xtext.scoping.IScope;

public class PatternSymbolScope implements IScope {

    public record VisibleMembers(List<ClassDeclaration> classes, Map<String, Set<Declaration>> byName) {}

    private final IScope outerScope;
    private final EObject context;
    private final DomainMemberCollectionProvider domainMemberCollectionProvider;
    private final IQualifiedNameProvider qualifiedNameProvider;
    private final Supplier<VisibleMembers> visibleMembers;

    public PatternSymbolScope(
            IScope outerScope,
            EObject context,
            DomainMemberCollectionProvider domainMemberCollectionProvider,
            IQualifiedNameProvider qualifiedNameProvider,
            Supplier<VisibleMembers> visibleMembers) {
        this.outerScope = outerScope;
        this.context = context;
        this.domainMemberCollectionProvider = domainMemberCollectionProvider;
        this.qualifiedNameProvider = qualifiedNameProvider;
        this.visibleMembers = visibleMembers;
    }

    @Override
    public IEObjectDescription getSingleElement(QualifiedName name) {
        return Iterables.getFirst(getElements(name), null);
    }

    @Override
    public Iterable<IEObjectDescription> getElements(QualifiedName name) {
        var owner = getDefinitionOwnerOrNull();
        if (owner != null && name.getSegmentCount() == 1) {
            var ownMember = getMemberOrNull(owner, name.getFirstSegment());
            if (ownMember != null) {
                return List.of(EObjectDescription.create(name, ownMember));
            }
        }
        var elements = outerScope.getElements(name);
        if (name.getSegmentCount() > 1 && elements.iterator().hasNext()) {
            return elements;
        }
        // a class member and anything else of one simple name are ambiguous, which the validator reports
        return Iterables.concat(elements, getMemberDeclarations(name));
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
        var owner = getDefinitionOwnerOrNull();
        if (owner != null && object instanceof Declaration member) {
            var name = NamingUtil.getName(member);
            if (name != null && getMemberOrNull(owner, name) == member) {
                return List.of(EObjectDescription.create(QualifiedName.create(name), member));
            }
        }
        var elements = outerScope.getElements(object);
        if (elements.iterator().hasNext()) {
            return List.of(elements.iterator().next());
        }
        var name = memberNameOrNull(object);
        if (name == null) {
            return List.of();
        }
        return List.of(EObjectDescription.create(name, object));
    }

    public static QualifiedName memberNameOrNull(EObject object) {
        var name = NamingUtil.getName(object);
        if (name == null) {
            return null;
        }
        return switch (object.eContainer()) {
            case ClassDeclaration owner -> QualifiedName.create(NamingUtil.getName(owner), name);
            case FeatureDeclaration owner
            when memberNameOrNull(owner) instanceof QualifiedName ownerName -> ownerName.append(name);
            case null, default -> null;
        };
    }

    @Override
    public Iterable<IEObjectDescription> getAllElements() {
        var listedNames = new HashSet<QualifiedName>();
        var listed = new ArrayList<IEObjectDescription>();
        var owner = getDefinitionOwnerOrNull();
        if (owner != null) {
            var ownMembers = domainMemberCollectionProvider.getMembers(owner).getExportedObjects();
            for (var description : ownMembers) {
                if (listedNames.add(description.getName())) {
                    listed.add(description);
                }
            }
        }
        var members = visibleMembers.get();
        for (var entry : members.byName().entrySet()) {
            var name = QualifiedName.create(entry.getKey());
            if (entry.getValue().size() == 1
                    && !listedNames.contains(name)
                    && outerScope.getSingleElement(name) == null) {
                var member = entry.getValue().iterator().next();
                listedNames.add(name);
                listed.add(EObjectDescription.create(name, member));
            }
        }
        var outer = Iterables.filter(outerScope.getAllElements(), description -> {
            var name = description.getName();
            var ambiguous = name.getSegmentCount() == 1 && members.byName().containsKey(name.getFirstSegment());
            return !listedNames.contains(name) && !ambiguous;
        });
        var qualified = Iterables.concat(Iterables.transform(members.classes(), classDeclaration -> {
            var simpleName = QualifiedName.create(NamingUtil.getName(classDeclaration));
            var fullName = qualifiedNameProvider.getFullyQualifiedName(classDeclaration);
            var classNames = fullName == null || fullName.equals(simpleName)
                    ? List.of(simpleName)
                    : List.of(simpleName, fullName);
            var exportedMembers =
                    domainMemberCollectionProvider.getMembers(classDeclaration).getExportedObjects();
            var qualifiedMembers = new ArrayList<IEObjectDescription>();
            for (var className : classNames) {
                for (var description : exportedMembers) {
                    addQualifiedMember(
                            className.append(description.getName()), description.getEObjectOrProxy(), qualifiedMembers);
                }
            }
            return qualifiedMembers;
        }));
        return Iterables.concat(listed, outer, qualified);
    }

    private static void addQualifiedMember(
            QualifiedName name, EObject member, List<IEObjectDescription> qualifiedMembers) {
        qualifiedMembers.add(EObjectDescription.create(name, member));
        if (member instanceof FeatureDeclaration feature) {
            for (var innerFeature : feature.getInnerFeatures()) {
                addQualifiedMember(name.append(innerFeature.getName()), innerFeature, qualifiedMembers);
            }
        }
    }

    private List<IEObjectDescription> getMemberDeclarations(QualifiedName name) {
        if (name.getSegmentCount() > 1) {
            var owner = getOwnerOrNull(name.skipLast(1));
            if (owner == null) {
                return List.of();
            }
            var member = getMemberOrNull(owner, name.getLastSegment());
            if (member == null) {
                return List.of();
            }
            return List.of(EObjectDescription.create(name, member));
        }
        var descriptions = new ArrayList<IEObjectDescription>();
        for (var member : visibleMembers.get().byName().getOrDefault(name.getFirstSegment(), Set.of())) {
            // the outer scope records the qualified name, so this file relinks when the member changes
            outerScope.getSingleElement(qualifiedNameProvider.getFullyQualifiedName(member));
            descriptions.add(EObjectDescription.create(name, member));
        }
        return descriptions;
    }

    private EObject getMemberOrNull(DomainDeclaration owner, String name) {
        var members = domainMemberCollectionProvider
                .getMembers(owner)
                .getExportedObjects(OxstsPackage.Literals.DECLARATION, QualifiedName.create(name), false)
                .iterator();
        if (!members.hasNext()) {
            return null;
        }
        return members.next().getEObjectOrProxy();
    }

    private ClassDeclaration getDefinitionOwnerOrNull() {
        return EcoreUtil2.getContainerOfType(context, ClassDeclaration.class);
    }

    private DomainDeclaration getOwnerOrNull(QualifiedName name) {
        var owner = outerScope.getSingleElement(name);
        if (owner != null && OxstsPackage.Literals.CLASS_DECLARATION.isSuperTypeOf(owner.getEClass())) {
            var classDeclaration = (ClassDeclaration) EcoreUtil.resolve(owner.getEObjectOrProxy(), context);
            if (classDeclaration.eIsProxy()) {
                return null;
            }
            return classDeclaration;
        }
        if (name.getSegmentCount() == 1) {
            return null;
        }
        var featureOwner = getOwnerOrNull(name.skipLast(1));
        if (featureOwner != null
                && getMemberOrNull(featureOwner, name.getLastSegment()) instanceof FeatureDeclaration feature) {
            return feature;
        }
        return null;
    }
}
