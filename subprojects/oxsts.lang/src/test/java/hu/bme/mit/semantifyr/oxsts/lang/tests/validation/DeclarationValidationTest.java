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
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import java.util.ArrayList;
import org.apache.logging.log4j.core.LogEvent;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.validation.CheckMode;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class DeclarationValidationTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Test
    void abstractMembersOfAnAbstractClassPass() {
        var parsedPackage = parseHelper.parse("""
            package test
            abstract class Shape {
                abstract tran grow()
                abstract prop area(): int
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void abstractTransitionOfAConcreteClassIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Shape {
                abstract tran grow()
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.MEMBER_NOT_IN_ABSTRACT_CLASS, 3);
    }

    @Test
    void abstractPropertyOfAConcreteClassIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Shape {
                abstract prop area(): int
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.MEMBER_NOT_IN_ABSTRACT_CLASS, 3);
    }

    @Test
    void concreteClassLeavingAnInheritedAbstractMemberIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            abstract class Shape {
                abstract tran grow()
                abstract prop area(): int
            }
            class Square : Shape {
                redefine tran grow() {
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertHasValidationIssue(
                OxstsIssueCodes.ABSTRACT_CLASS_INHERITED_MEMBERS_NOT_REDEFINED, "'area'");
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.ABSTRACT_CLASS_INHERITED_MEMBERS_NOT_REDEFINED, 6);
    }

    @Test
    void abstractVerificationCaseIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            @VerificationCase
            abstract class Case {
                var count: int := 0
                redefine prop {
                    return AG count == 0
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.ABSTRACT_VERIFICATION_CASE, 3);
    }

    @Test
    void concreteVerificationCasePasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            @VerificationCase
            class Case {
                var count: int := 0
                redefine prop {
                    return AG count == 0
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void redefinitionWithoutAnInheritedMemberIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item { }
            class Base { }
            class Child : Base {
                redefine tran step() { }
                redefine prop ready(): bool { return true }
                redefine contains part: Item
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .extracting(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(
                        OxstsIssueCodes.REDEFINED_NOT_FOUND_ISSUE + "@5",
                        OxstsIssueCodes.REDEFINED_NOT_FOUND_ISSUE + "@6",
                        OxstsIssueCodes.REDEFINED_NOT_FOUND_ISSUE + "@7");
    }

    @Test
    void redefinitionOfAnInheritedMemberPasses() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item { }
            class Base {
                tran step() { }
                prop ready(): bool { return false }
                contains part: Item
            }
            class Child : Base {
                redefine tran step() { }
                redefine prop ready(): bool { return true }
                redefine contains part: Item
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void memberWithAnInheritedNameWarnsWithoutRedefine() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Base {
                tran step() { }
            }
            class Child : Base {
                tran step() { }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationErrors();
        assertThat(parsedPackage.getIssues()).singleElement().satisfies(issue -> {
            assertThat(issue.getCode()).isEqualTo(OxstsIssueCodes.ELEMENT_SHADOWED);
            assertThat(issue.getSeverity()).isEqualTo(Severity.WARNING);
            assertThat(issue.getLineNumber()).isEqualTo(6);
        });
    }

    @Test
    void parameterAndLocalVariableMayShareTheNameOfAnOwnMember() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var value: int := 0
                tran set(value: int) {
                    self.value := value
                }
                tran reset() {
                    var value: int := 0
                    self.value := value
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void parameterAndLocalVariableMayShareTheNameOfAnInheritedMember() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Base {
                var value: int := 0
            }
            class Holder : Base {
                tran set(value: int) {
                    self.value := value
                }
                tran reset() {
                    var value: int := 0
                    self.value := value
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void anonymousMembersWithoutRedefineWarnAsShadowing() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Machine {
                var count: int := 0
                init {
                    count := 1
                }
                tran {
                    count := 2
                }
                prop {
                    return AG count == 0
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .extracting(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(
                        OxstsIssueCodes.ELEMENT_SHADOWED + "@4",
                        OxstsIssueCodes.ELEMENT_SHADOWED + "@7",
                        OxstsIssueCodes.ELEMENT_SHADOWED + "@10");
    }

    @Test
    void anonymousAbstractMembersAreRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            abstract class Machine {
                abstract init
                abstract tran
                abstract prop
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .extracting(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(
                        OxstsIssueCodes.ANONYMOUS_ABSTRACT_MEMBER + "@3",
                        OxstsIssueCodes.ANONYMOUS_ABSTRACT_MEMBER + "@4",
                        OxstsIssueCodes.ANONYMOUS_ABSTRACT_MEMBER + "@5");
    }

    @Test
    void twoAnonymousTransitionsOfOneKindAreRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Machine {
                var count: int := 0
                tran {
                    count := 1
                }
                init {
                    count := 0
                }
                tran {
                    count := 2
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .extracting(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(
                        OxstsIssueCodes.DUPLICATE_NAME_ISSUE + "@4", OxstsIssueCodes.DUPLICATE_NAME_ISSUE + "@10");
    }

    @Test
    void twoAnonymousPropertiesAreRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Machine {
                var count: int := 0
                prop {
                    return AG count == 0
                }
                prop {
                    return EF count == 1
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .extracting(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(
                        OxstsIssueCodes.DUPLICATE_NAME_ISSUE + "@4", OxstsIssueCodes.DUPLICATE_NAME_ISSUE + "@7");
    }

    @Test
    void duplicateTopLevelNamesAreRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Twin { }
            enum Twin { Single }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return OxstsIssueCodes.DUPLICATE_NAME_ISSUE.equals(issue.getCode());
                })
                .extracting(issue -> {
                    return issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(2, 3);
    }

    @Test
    void duplicateClassMembersAreRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var step: int := 0
                tran step() { }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return OxstsIssueCodes.DUPLICATE_NAME_ISSUE.equals(issue.getCode());
                })
                .extracting(issue -> {
                    return issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(3, 4);
    }

    @Test
    void duplicateEnumLiteralsAreRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            enum Color {
                Red,
                Green,
                Red,
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return OxstsIssueCodes.DUPLICATE_NAME_ISSUE.equals(issue.getCode());
                })
                .extracting(issue -> {
                    return issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(3, 5);
    }

    @Test
    void duplicateInnerFeaturesAreRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Item {
            }
            class Inner {
                refers target: Item[0..1]
            }
            class Outer {
                contains first: Item
                contains second: Item
                contains inner: Inner {
                    redefine refers target: Item[0..1] = first
                    redefine refers target: Item[0..1] = second
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return OxstsIssueCodes.DUPLICATE_NAME_ISSUE.equals(issue.getCode());
                })
                .extracting(issue -> {
                    return issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(11, 12);
    }

    @Test
    void externDatatypeOutsideTheBuiltinLibraryIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            extern datatype byte
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.DATA_TYPE_NOT_IN_BUILTIN_ISSUE, 2);
    }

    @Test
    void matchingContainmentAndContainerPass() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Parent {
                contains kid: Child[1] opposite owner
            }
            class Child {
                container owner: Parent[1] opposite kid
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertNoValidationIssues();
    }

    @Test
    void containerWithoutOppositeIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Parent {
            }
            class Child {
                container owner: Parent[1]
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.INCORRECT_OPPOSITE, 5);
    }

    @Test
    void oppositeThatDoesNotPointBackIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Parent {
                contains kid: Child[1] opposite owner
                contains other: Child[1]
            }
            class Child {
                container owner: Parent[1] opposite other
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .extracting(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(
                        OxstsIssueCodes.INCORRECT_OPPOSITE + "@4", OxstsIssueCodes.INCORRECT_OPPOSITE + "@7");
    }

    @Test
    void containmentPairedWithAReferenceIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Parent {
                contains kid: Child[1] opposite owner
            }
            class Child {
                refers owner: Parent[1] opposite kid
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.INCORRECT_OPPOSITE, 3);
    }

    @Test
    void containerPairedWithAReferenceIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Parent {
                refers kid: Child[1] opposite owner
            }
            class Child {
                container owner: Parent[1] opposite kid
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.INCORRECT_OPPOSITE, 6);
    }

    @Test
    void variableWithoutATypeTakesTheTypeOfItsInitialValue() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                var count := 0
                redefine tran {
                    count := true
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.TYPE_MISMATCH, 5);
    }

    @Test
    void callingAVariableIsRejected() {
        var loggedErrors = new ArrayList<LogEvent>();
        var parsedPackage = ValidatorErrorLog.recording(loggedErrors, () -> {
            return parseHelper.parse("""
                    package test
                    class Holder {
                        var count: int := 0
                        var result: int := 0
                        redefine tran {
                            result := count()
                        }
                    }
                    """, CheckMode.ALL);
        });

        assertThat(loggedErrors).isEmpty();
        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.INCORRECT_CALLED_ELEMENT, 6);
    }

    @Test
    void assigningAFeatureIsRejected() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Holder {
                refers limit: int = 3
                redefine tran {
                    limit := 4
                }
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        parsedPackage.assertOnlyValidationErrorsAre(OxstsIssueCodes.INCORRECT_ASSIGNMENT, 5);
    }

    @Test
    void aClassRedefiningParentIsContainedOnlyThroughTheOppositeOfThatContainer() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Folder {
                contains files: File[0..*] opposite parent
                contains file: File subsets files
            }
            class File {
                redefine container parent: Folder opposite files
            }
            global containment loose: File
            class Case {
                contains folder: Folder
                contains stray: File
            }
            """, CheckMode.ALL);

        parsedPackage.assertNoResourceErrors();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .extracting(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactlyInAnyOrder(
                        OxstsIssueCodes.CONTAINMENT_NOT_THROUGH_PARENT + "@9",
                        OxstsIssueCodes.CONTAINMENT_NOT_THROUGH_PARENT + "@12");
    }
}
