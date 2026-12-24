/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.naming.NamingUtil;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.AbstractMemberAnalysis;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import java.util.List;
import org.eclipse.emf.ecore.EObject;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class AbstractMemberAnalysisTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private AbstractMemberAnalysis abstractMemberAnalysis;

    @Test
    void anAbstractMemberStaysInheritedUntilARedefinitionAlongTheChain() {
        var parsedPackage = parse("""
            package test
            abstract class Shape {
                abstract tran grow()
                abstract prop area(): int
            }
            abstract class Polygon : Shape {
                redefine tran grow() {
                }
            }
            class Square : Polygon {
                redefine prop area(): int {
                    return 4
                }
            }
            """);

        assertThat(names(abstractMemberAnalysis.inheritedAbstractMembers(
                        parsedPackage.classByName("Polygon").eObject())))
                .containsExactly("area");
        assertThat(abstractMemberAnalysis.inheritedAbstractMembers(
                        parsedPackage.classByName("Square").eObject()))
                .isEmpty();
    }

    @Test
    void anAbstractFeatureWithoutSubsettersIsUnrealized() {
        var parsedPackage = parse("""
            package test
            class Item {
            }
            class Box {
                features payload: Item
            }
            """);

        assertThat(names(abstractMemberAnalysis.unrealizedAbstractFeatures(
                        parsedPackage.classByName("Box").eObject())))
                .containsExactly("payload");
    }

    @Test
    void aRedefinitionAsAContainmentRealizesAnInheritedAbstractFeature() {
        var parsedPackage = parse("""
            package test
            class Item {
            }
            abstract class Container {
                features payload: Item
            }
            class Box : Container {
                redefine contains payload: Item
            }
            """);

        assertThat(abstractMemberAnalysis.unrealizedAbstractFeatures(
                        parsedPackage.classByName("Box").eObject()))
                .isEmpty();
    }

    @Test
    void aSubsetterRealizesAnInheritedAbstractFeature() {
        var parsedPackage = parse("""
            package test
            class Item {
            }
            abstract class Container {
                features payload: Item[0..*]
            }
            class Box : Container {
                contains first: Item subsets payload
            }
            """);

        assertThat(abstractMemberAnalysis.unrealizedAbstractFeatures(
                        parsedPackage.classByName("Box").eObject()))
                .isEmpty();
    }

    @Test
    void aSubsetterOfTheRedefinedFeatureRealizesItsAbstractRedefinition() {
        var parsedPackage = parse("""
            package test
            class Item {
            }
            abstract class Container {
                features payload: Item[0..*]
                contains first: Item subsets payload
            }
            class Box : Container {
                redefine features payload: Item[0..*]
            }
            """);

        assertThat(abstractMemberAnalysis.unrealizedAbstractFeatures(
                        parsedPackage.classByName("Box").eObject()))
                .isEmpty();
    }

    private WrappedOxstsPackage parse(String source) {
        var parsedPackage = parseHelper.parse(source);
        parsedPackage.assertNoResourceErrors();
        return parsedPackage;
    }

    private static List<String> names(List<? extends EObject> elements) {
        return elements.stream().map(NamingUtil::getName).toList();
    }
}
