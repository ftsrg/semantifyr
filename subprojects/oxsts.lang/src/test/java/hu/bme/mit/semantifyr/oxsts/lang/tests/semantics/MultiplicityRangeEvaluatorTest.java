/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.MultiplicityRangeEvaluator;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.BooleanEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.EvaluationFailureException;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.IntegerEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedClass;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class MultiplicityRangeEvaluatorTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private MultiplicityRangeEvaluator multiplicityRangeEvaluator;

    private WrappedClass store;

    @BeforeEach
    void parseStore() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Store {
                refers capacity: int = 3
                var slots: int[capacity] := [0, ...]
                var flags: bool[2] := [false, ...]
            }
            """);
        parsedPackage.assertNoResourceErrors();
        store = parsedPackage.classByName("Store");
    }

    @Test
    void aSizePerInstanceTakesTheIntegerItsInstanceGives() {
        var slots = store.variableByName("slots").typeSpecification();

        var range = multiplicityRangeEvaluator.evaluatePerInstance(slots, expression -> {
            return new IntegerEvaluation(3);
        });

        assertThat(range.getLowerBound()).isEqualTo(3);
        assertThat(range.getUpperBound()).isEqualTo(3);
    }

    @Test
    void aSizePerInstanceTakesTheRangeItsInstanceGives() {
        var slots = store.variableByName("slots").typeSpecification();
        var size = RangeEvaluation.of(1, 4);

        var range = multiplicityRangeEvaluator.evaluatePerInstance(slots, expression -> {
            return size;
        });

        assertThat(range).isSameAs(size);
    }

    @Test
    void aSizePerInstanceThatIsNoIntegerOrRangeFails() {
        var slots = store.variableByName("slots").typeSpecification();

        assertThatThrownBy(() -> {
                    multiplicityRangeEvaluator.evaluatePerInstance(slots, expression -> {
                        return new BooleanEvaluation(true);
                    });
                })
                .isInstanceOf(EvaluationFailureException.class);
    }

    @Test
    void aSizeTheSameForEveryInstanceIsKeptWithoutAskingTheInstance() {
        var flags = store.variableByName("flags").typeSpecification();

        var range = multiplicityRangeEvaluator.evaluatePerInstance(flags, expression -> {
            throw new AssertionError("A size the same for every instance needs no instance");
        });

        assertThat(range.getLowerBound()).isEqualTo(2);
        assertThat(range.getUpperBound()).isEqualTo(2);
    }
}
