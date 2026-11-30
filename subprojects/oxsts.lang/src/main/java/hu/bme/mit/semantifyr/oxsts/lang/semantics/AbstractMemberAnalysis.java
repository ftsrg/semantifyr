/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.scoping.domain.DomainMemberCollectionProvider;
import hu.bme.mit.semantifyr.oxsts.lang.utils.OxstsUtils;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Declaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.FeatureKind;
import java.util.List;

public class AbstractMemberAnalysis {

    @Inject
    private DomainMemberCollectionProvider domainMemberCollectionProvider;

    @Inject
    private FeatureSubSettersFinder featureSubSettersFinder;

    public List<Declaration> inheritedAbstractMembers(ClassDeclaration classDeclaration) {
        return domainMemberCollectionProvider.getMemberCollection(classDeclaration).getDeclarations().stream()
                .filter(OxstsUtils::isDeclarationAbstract)
                .filter(member -> {
                    return member.eContainer() != classDeclaration;
                })
                .toList();
    }

    // the compiler evaluates a `features` slot through its subsetters, and fails when there are none
    public List<FeatureDeclaration> unrealizedAbstractFeatures(ClassDeclaration classDeclaration) {
        return domainMemberCollectionProvider.getMemberCollection(classDeclaration).getDeclarations().stream()
                .filter(FeatureDeclaration.class::isInstance)
                .map(FeatureDeclaration.class::cast)
                .filter(feature -> {
                    return feature.getKind() == FeatureKind.FEATURE
                            && featureSubSettersFinder
                                    .getSubSetters(classDeclaration, feature)
                                    .isEmpty();
                })
                .toList();
    }
}
