/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.OppositeHandler;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class OppositeHandlerTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private OppositeHandler oppositeHandler;

    @Test
    void aRedefinitionWithoutAnOppositeKeepsTheOppositeOfTheRedefinedFeature() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node {
                derived refers incoming: Edge[0..*] opposite target
            }
            class Station : Node {
                redefine derived refers incoming: Edge[0..*]
            }
            class Edge {
                refers target: Node opposite incoming
            }
            """);
        parsedPackage.assertNoResourceErrors();
        var redefinition =
                parsedPackage.classByName("Station").featureByName("incoming").eObject();
        var target = parsedPackage.classByName("Edge").featureByName("target").eObject();

        assertThat(oppositeHandler.getOppositeFeature(redefinition)).isSameAs(target);
    }
}
