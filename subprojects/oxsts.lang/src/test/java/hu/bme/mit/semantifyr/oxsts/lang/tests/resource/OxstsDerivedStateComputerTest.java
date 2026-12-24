/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.resource;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.resource.DerivedStateAwareResource;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class OxstsDerivedStateComputerTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void aCopiedPatternKeepsTheVariablesItWasCopiedWithAcrossADiscardAndAnInstall() {
        var parsedPackage = parseHelper.parse("""
                package test

                class Node {
                    refers next: Node[0..*]

                    error pred looped() {
                        next(self, other)
                        next(other, self)
                    }
                }
                """);
        parsedPackage.assertNoResourceErrors();
        var modelPackage = parsedPackage.getOxstsPackage();
        var copy = EcoreUtil.copy(parsedPackage.classByName("Node").eObject());
        copy.setName("Copy");
        modelPackage.getDeclarations().add(copy);
        var resource = (DerivedStateAwareResource) modelPackage.eResource();

        resource.discardDerivedState();
        resource.installDerivedState(false);

        var pattern = (PatternDeclaration) copy.getMembers().get(1);
        var body = pattern.getBodies().getFirst();
        assertThat(pattern.getSelfVariable()).isNotNull();
        assertThat(body.getImplicitVariables()).hasSize(1);
        assertThat(EcoreUtil2.eAllOfType(body, PatternVariableReference.class))
                .extracting(PatternVariableReference::getVariable)
                .containsExactly(
                        pattern.getSelfVariable(),
                        body.getImplicitVariables().getFirst(),
                        body.getImplicitVariables().getFirst(),
                        pattern.getSelfVariable());
    }
}
