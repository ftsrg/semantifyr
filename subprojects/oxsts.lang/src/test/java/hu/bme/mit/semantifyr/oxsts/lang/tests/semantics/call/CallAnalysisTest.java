/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics.call;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.call.CallAnalysis;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression;
import java.util.List;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class CallAnalysisTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private CallAnalysis callAnalysis;

    @Test
    void aResolvedCallCallsItsDeclaration() {
        var parsedPackage = parseHelper.parse(counterHostCalling("counter.add(1)"));
        parsedPackage.assertNoResourceErrors();

        var called = callAnalysis.calledDeclaration(
                calls(parsedPackage.getOxstsPackage()).getFirst());

        assertThat(called)
                .isSameAs(parsedPackage
                        .classByName("Counter")
                        .namedTransition("add")
                        .eObject());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "counter.missing()",
                "counter.",
                "counter.missing(1, value = 2)",
            })
    void aHalfWrittenNavigationCallsNothing(String call) {
        var parsedPackage = parseHelper.parse(counterHostCalling(call));
        assertThat(parsedPackage.getResourceErrors()).isNotEmpty();

        var calls = calls(parsedPackage.getOxstsPackage());

        assertThat(calls).isNotEmpty().allSatisfy(callExpression -> {
            assertThat(callAnalysis.calledDeclaration(callExpression)).isNull();
        });
    }

    @ParameterizedTest
    @CsvSource(
            delimiter = '|',
            nullValues = "none",
            value = {
                "contains held: Worker              |                    | held.step()  | 1..1 | false",
                "contains held: Worker[0..1]        |                    | held?.step() | 0..1 | false",
                "contains held: Worker[0..*]        |                    | held.step()  | 0..* | true",
                "refers held: Worker[]              |                    | held.step()  | *..* | true",
                "var held: Worker := lead           |                    | held.step()  | 1..1 | false",
                "var held: Worker[0..1] := nothing  |                    | held?.step() | 0..1 | false",
                "                                   | held: Worker       | held.step()  | 1..1 | false",
                "                                   | held: Worker[0..1] | held?.step() | 0..1 | false",
            })
    void theHolderOfACallIsTheNavigatedMemberWithItsMultiplicity(
            String member, String parameter, String call, String range, boolean manyValued) {
        var parsedPackage = parseHelper.parse(
                """
            package test
            class Worker {
                tran step() {
                }
            }
            class Host {
                contains lead: Worker
                %s
                tran act(%s) {
                    inline %s
                }
            }
            """.formatted(member == null ? "" : member, parameter == null ? "" : parameter, call));
        parsedPackage.assertNoResourceErrors();

        var holder = callAnalysis.holder(calls(parsedPackage.getOxstsPackage()).getFirst());

        assertThat(holder.member().getName()).isEqualTo("held");
        assertThat(rangeText(holder.range())).isEqualTo(range);
        assertThat(holder.isManyValued()).isEqualTo(manyValued);
    }

    @Test
    void theHolderOfACallThroughANavigationChainIsItsLastMember() {
        var calls = callsOfTeamHost();

        var holder = callAnalysis.holder(calls.getFirst());

        assertThat(holder.member().getName()).isEqualTo("first");
        assertThat(holder.isManyValued()).isFalse();
    }

    @Test
    void aCallThroughALoopVariableOrAnArraySlotOrWithoutNavigationHasNoHolder() {
        var calls = callsOfTeamHost();

        assertThat(calls.subList(1, calls.size())).hasSize(3).allSatisfy(call -> {
            assertThat(callAnalysis.holder(call)).isNull();
        });
    }

    private List<CallSuffixExpression> callsOfTeamHost() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Worker {
                tran step() {
                }
            }
            class Team {
                contains workers: Worker[0..*]
                contains first: Worker subsets workers
            }
            class Host {
                contains team: Team
                var queue: Worker[2] := [team.first, team.first]
                tran local() {
                }
                redefine tran {
                    inline team.first.step()
                    inline for (worker in team.workers) {
                        inline worker.step()
                    }
                    inline queue[0].step()
                    inline local()
                }
            }
            """);
        parsedPackage.assertNoResourceErrors();
        return calls(parsedPackage.getOxstsPackage());
    }

    private static String rangeText(RangeEvaluation range) {
        var lowerBound = range.getLowerBound() == RangeEvaluation.NEGATIVE_INFINITY
                ? "*"
                : String.valueOf(range.getLowerBound());
        var upperBound =
                range.getUpperBound() == RangeEvaluation.INFINITY ? "*" : String.valueOf(range.getUpperBound());
        return lowerBound + ".." + upperBound;
    }

    private static String counterHostCalling(String call) {
        return """
            package test
            class Counter {
                var count: int := 0
                tran add(value: int) {
                    count := count + value
                }
            }
            class Host {
                contains counter: Counter
                redefine tran {
                    inline %s
                }
            }
            """.formatted(call);
    }

    private static List<CallSuffixExpression> calls(EObject root) {
        return EcoreUtil2.eAllOfType(root, CallSuffixExpression.class);
    }
}
