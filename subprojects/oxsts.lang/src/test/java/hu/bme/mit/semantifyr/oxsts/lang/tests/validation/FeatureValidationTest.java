/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.validation;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class FeatureValidationTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void derivedReferenceWithoutAnOppositeIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node {
                derived refers neighbours: Node[0..*]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(parsedPackage, OxstsIssueCodes.UNSUPPORTED_FEATURE + "@3");
    }

    @Test
    void derivedReferenceWithAnOppositePasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node {
                derived refers incoming: Edge[0..*] opposite target
            }
            class Edge {
                refers target: Node opposite incoming
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void derivedReferencesOppositeToEachOtherAreRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node {
                derived refers a: Node[0..*] opposite b
                derived refers b: Node[0..*] opposite a
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(
                parsedPackage, OxstsIssueCodes.INCORRECT_OPPOSITE + "@3", OxstsIssueCodes.INCORRECT_OPPOSITE + "@4");
    }

    @Test
    void derivedReferenceInheritingADerivedOppositeIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node {
                derived refers incoming: Node[0..*] opposite targets
                refers targets: Node[0..*] opposite incoming
                derived refers subsetting: Node[0..*] subsets targets
            }
            class Redefining : Node {
                redefine derived refers targets: Node[0..*]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(
                parsedPackage, OxstsIssueCodes.INCORRECT_OPPOSITE + "@5", OxstsIssueCodes.INCORRECT_OPPOSITE + "@8");
    }

    @Test
    void subsettingABoundReferenceIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item { }
            class Holder {
                contains first: Item
                contains second: Item
                refers chosen: Item[0..*] = first
                refers extra: Item[0..1] subsets chosen = second
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(parsedPackage, OxstsIssueCodes.INCORRECT_SUBSETS + "@7");
    }

    @Test
    void subsettingADerivedReferenceIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node {
                derived refers incoming: Edge[0..*] opposite target
                refers preferred: Edge[0..1] subsets incoming
            }
            class Edge {
                refers target: Node opposite incoming
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(parsedPackage, OxstsIssueCodes.INCORRECT_SUBSETS + "@4");
    }

    @Test
    void subsettingAnUnboundReferencePasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item { }
            class Holder {
                contains first: Item
                refers all: Item[0..*]
                refers chosen: Item[0..1] subsets all = first
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void concreteClassLeavingAnInheritedAbstractFeatureIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item { }
            abstract class Container {
                features payload: Item
            }
            class Box : Container { }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(parsedPackage, OxstsIssueCodes.ABSTRACT_FEATURE_NOT_REALIZED + "@6");
        parsedPackage.assertHasValidationIssue(OxstsIssueCodes.ABSTRACT_FEATURE_NOT_REALIZED, "'payload'");
    }

    @Test
    void abstractClassMayLeaveAnAbstractFeature() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item { }
            abstract class Container {
                features payload: Item
            }
            abstract class Crate : Container { }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void aContainmentOfASubtypeOfTheRedefinedChildrenPasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item { }
            class Special : Item { }
            class Holder {
                redefine contains children: Item[0..*]
                contains first: Item
                contains special: Special
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void aContainmentOfAnotherTypeThanTheRedefinedChildrenIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item { }
            class Other { }
            class Holder {
                redefine contains children: Item[0..*]
                contains other: Other
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(parsedPackage, OxstsIssueCodes.INCORRECT_SUBSETS + "@6");
    }

    @Test
    void aRedefinitionOfChildrenOverAnInheritedContainmentOfAnotherTypeIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item { }
            class Other { }
            class Base {
                contains other: Other
            }
            class Holder : Base {
                redefine contains children: Item[0..*]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(parsedPackage, OxstsIssueCodes.INCORRECT_SUBSETS + "@7");
    }

    @Test
    void aContainmentOfAnotherTypeInAFeatureRedefiningChildrenIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item { }
            class Other { }
            class Box { }
            class Holder {
                contains box: Box {
                    redefine contains children: Item[0..*]
                    contains other: Other
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(parsedPackage, OxstsIssueCodes.INCORRECT_SUBSETS + "@8");
    }

    @Test
    void valuesReadingEachOtherAreRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Queue {
                refers entry: int = capacity
                refers capacity: int = limit + limit
                refers limit: int = capacity
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(parsedPackage, OxstsIssueCodes.RECURSIVE_FEATURE + "@4", OxstsIssueCodes.RECURSIVE_FEATURE + "@5");
    }

    @Test
    void valueReadingAFeatureItSubsetsIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item { }
            class Host {
                refers items: Item[0..*]
                refers chosen: Item[0..*] subsets items = items
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(parsedPackage, OxstsIssueCodes.RECURSIVE_FEATURE + "@5");
    }

    @Test
    void valueReadingTheDerivedFeatureOppositeToItIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node {
                refers next: Node[0..1] opposite previous = previous
                derived refers previous: Node[0..1] opposite next
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(parsedPackage, OxstsIssueCodes.RECURSIVE_FEATURE + "@3");
    }

    @Test
    void valueReadingItsFeatureOnAnotherInstanceIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Node {
                refers next: Node
                refers depth: int = next.depth + 1
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertErrors(parsedPackage, OxstsIssueCodes.RECURSIVE_FEATURE + "@4");
    }

    private static void assertErrors(WrappedOxstsPackage parsedPackage, String... codesAtLines) {
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .extracting(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(codesAtLines);
    }
}
