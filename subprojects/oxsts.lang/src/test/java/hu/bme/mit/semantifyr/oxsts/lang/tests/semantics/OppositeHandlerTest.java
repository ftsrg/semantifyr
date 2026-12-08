/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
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

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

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

    @Test
    void aContainmentWithoutAnOppositeOfItsOwnHasTheParentOfAnything() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Room { }
            class House {
                contains rooms: Room[0..*]
            }
            """);
        parsedPackage.assertNoResourceErrors();
        var rooms = parsedPackage.classByName("House").featureByName("rooms").eObject();

        assertThat(oppositeHandler.getOppositeFeatures(rooms))
                .containsExactly(builtinSymbolResolver.anythingParent(rooms));
    }

    @Test
    void aContainmentWithAnOppositeOfItsOwnListsItBeforeTheParentOfAnything() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Room {
                container house: House opposite rooms
            }
            class House {
                contains rooms: Room[0..*] opposite house
            }
            """);
        parsedPackage.assertNoResourceErrors();
        var rooms = parsedPackage.classByName("House").featureByName("rooms").eObject();
        var house = parsedPackage.classByName("Room").featureByName("house").eObject();

        assertThat(oppositeHandler.getOppositeFeatures(rooms))
                .containsExactly(house, builtinSymbolResolver.anythingParent(rooms));
    }
}
