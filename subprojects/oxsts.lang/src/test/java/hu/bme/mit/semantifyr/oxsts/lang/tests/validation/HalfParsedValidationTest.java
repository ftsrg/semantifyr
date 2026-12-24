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
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import java.util.ArrayList;
import org.apache.logging.log4j.core.LogEvent;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.diagnostics.Diagnostic;
import org.eclipse.xtext.diagnostics.ExceptionDiagnostic;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.testing.util.ParseHelper;
import org.eclipse.xtext.util.CancelIndicator;
import org.eclipse.xtext.validation.CheckMode;
import org.eclipse.xtext.validation.IResourceValidator;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class HalfParsedValidationTest {

    @Inject
    private ParseHelper<OxstsModelPackage> parseHelper;

    @Inject
    private OxstsPackageParseHelper packageParseHelper;

    @Inject
    private IResourceValidator resourceValidator;

    @ParameterizedTest
    @ValueSource(
            strings = {
                "contains leaf",
                "contains",
                "refers leaf",
                "redefine refers",
                "redefine contains",
                "contains leaf: Leaf { contains }",
                "contains leaf: Leaf { redefine refers }",
            })
    void everyCheckCompletesOnAHalfParsedFeature(String member) throws Exception {
        var oxstsPackage = parseHelper.parse("""
            package test
            class Leaf {
                refers next: Leaf[0..1]
            }
            class Host {
                %s
            }
            """.formatted(member));
        assertThat(oxstsPackage.eResource().getErrors()).isNotEmpty();

        var loggedErrors = new ArrayList<LogEvent>();
        ValidatorErrorLog.recording(loggedErrors, () -> {
            return resourceValidator.validate(oxstsPackage.eResource(), CheckMode.ALL, CancelIndicator.NullImpl);
        });
        assertThat(loggedErrors).isEmpty();
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "counter :=",
                "counter",
                "counter := counter.",
                "inline counter.",
                "havoc()",
                "assume()",
                "if ()",
                "var",
            })
    void anIncompleteStatementReportsOnlyItsSyntaxError(String statement) {
        var parsedPackage = packageParseHelper.parse("""
            package test
            class Host {
                var counter: int := 0
                redefine tran {
                    %s
                }
            }
            """.formatted(statement), CheckMode.ALL);

        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> issue.getSeverity() == Severity.ERROR)
                .isNotEmpty()
                .allSatisfy(issue -> {
                    assertThat(issue.getCode()).isEqualTo(Diagnostic.SYNTAX_DIAGNOSTIC);
                });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "inline worker.",
                "inline worker.missing()",
                "inline worker.missing.step()",
                "inline worker.missing(1, value = 2)",
                "inline missing(value = 2)",
            })
    void aHalfWrittenCallReportsOnlyItsSyntaxOrLinkingError(String statement) throws Exception {
        var oxstsPackage = parseHelper.parse("""
            package test
            class Worker {
                tran step() { }
            }
            class Host {
                contains worker: Worker
                redefine tran {
                    %s
                }
            }
            """.formatted(statement));
        EcoreUtil.resolveAll(oxstsPackage);

        var loggedErrors = new ArrayList<LogEvent>();
        ValidatorErrorLog.recording(loggedErrors, () -> {
            return resourceValidator.validate(oxstsPackage.eResource(), CheckMode.ALL, CancelIndicator.NullImpl);
        });
        assertThat(loggedErrors).isEmpty();

        assertThat(oxstsPackage.eResource().getErrors()).noneMatch(ExceptionDiagnostic.class::isInstance);
        var issues = resourceValidator.validate(oxstsPackage.eResource(), CheckMode.ALL, CancelIndicator.NullImpl);
        assertThat(issues)
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .isNotEmpty()
                .allSatisfy(issue -> {
                    assertThat(issue.getCode()).isIn(Diagnostic.SYNTAX_DIAGNOSTIC, Diagnostic.LINKING_DIAGNOSTIC);
                });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "refers size: int = missing",
                "var elapsed: clock[missing] := 0",
                "var values: int[missing] := [0]",
                "contains parts: Worker[missing]",
            })
    void anUnresolvedNameInACompileTimePositionReportsOnlyItsLinkingError(String member) {
        var loggedErrors = new ArrayList<LogEvent>();
        var parsedPackage = ValidatorErrorLog.recording(loggedErrors, () -> {
            return packageParseHelper.parse("""
                    package test
                    class Worker {
                    }
                    class Host {
                        %s
                    }
                    """.formatted(member), CheckMode.ALL);
        });

        assertThat(loggedErrors).isEmpty();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .singleElement()
                .satisfies(issue -> {
                    assertThat(issue.getCode()).isEqualTo(Diagnostic.LINKING_DIAGNOSTIC);
                });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "inline missing()",
                "flag := missing()",
                "missing := true",
                "worker.missing := true",
                "havoc(missing)",
                "havoc(worker.missing)",
                "inline if (missing) { }",
                "inline for (index in 0..missing) { }",
                "var local: int[missing] := [0]",
            })
    void anUnresolvedNameReportsOnlyItsLinkingError(String statement) {
        var loggedErrors = new ArrayList<LogEvent>();
        var parsedPackage = ValidatorErrorLog.recording(loggedErrors, () -> {
            return packageParseHelper.parse("""
                    package test
                    class Worker {
                        var done: bool := false
                    }
                    class Host {
                        contains worker: Worker
                        var flag: bool := false
                        redefine tran {
                            %s
                        }
                    }
                    """.formatted(statement), CheckMode.ALL);
        });

        assertThat(loggedErrors).isEmpty();
        assertThat(parsedPackage.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .singleElement()
                .satisfies(issue -> {
                    assertThat(issue.getCode()).isEqualTo(Diagnostic.LINKING_DIAGNOSTIC);
                });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "signal(road) ==",
                "weight(road) * 2 <",
            })
    void aComparisonMissingAnOperandReportsOnlyItsSyntaxError(String literal) {
        var loggedErrors = new ArrayList<LogEvent>();
        var parsedPackage = ValidatorErrorLog.recording(loggedErrors, () -> {
            return packageParseHelper.parse("""
                    package test
                    enum Color {
                        Red,
                        Green
                    }
                    class Road {
                        refers signal: Color = Color::Red
                        refers weight: int = 1
                    }
                    pred lit(road: Road) {
                        %s
                    }
                    """.formatted(literal), CheckMode.ALL);
        });

        assertThat(loggedErrors).isEmpty();
        assertThat(parsedPackage.getIssues()).isNotEmpty().allSatisfy(issue -> {
            assertThat(issue.getCode()).isEqualTo(Diagnostic.SYNTAX_DIAGNOSTIC);
        });
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "color ==",
                "color == Color::",
            })
    void aPropertyMissingAnOperandLogsNoException(String expression) {
        var loggedErrors = new ArrayList<LogEvent>();
        ValidatorErrorLog.recording(loggedErrors, () -> {
            return packageParseHelper.parse("""
                    package test
                    enum Color {
                        Red,
                        Green
                    }
                    class Host {
                        var color: Color := Color::Red
                        prop {
                            return %s
                        }
                    }
                    """.formatted(expression), CheckMode.ALL);
        });

        assertThat(loggedErrors).isEmpty();
    }
}
