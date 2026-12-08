/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics;

import static org.assertj.core.api.Assertions.assertThat;

import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType.Kind;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsFactory;
import java.util.ArrayList;
import java.util.Arrays;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

public class PatternTypeTest {

    @Test
    void valuesOfAnEnumerationAgreeOnlyWithValuesOfTheSameEnumeration() {
        var colors = new PatternType(Kind.ENUM, OxstsFactory.eINSTANCE.createEnumDeclaration());
        var shapes = new PatternType(Kind.ENUM, OxstsFactory.eINSTANCE.createEnumDeclaration());

        assertThat(colors.agrees(colors)).isTrue();
        assertThat(colors.agrees(shapes)).isFalse();
    }

    @Test
    void instancesOfTwoUnrelatedClassesAgree() {
        var nodes = new PatternType(Kind.NODE, OxstsFactory.eINSTANCE.createClassDeclaration());
        var edges = new PatternType(Kind.NODE, OxstsFactory.eINSTANCE.createClassDeclaration());

        assertThat(nodes.agrees(edges)).isTrue();
    }

    @ParameterizedTest
    @EnumSource(
            value = Kind.class,
            names = {
                "STRING", "ENUM", "BOOL",
            })
    void aNonNumericValueIsComparedForEqualityOnly(Kind kind) {
        var type = new PatternType(kind, null);

        assertThat(Arrays.stream(ComparisonOp.values())
                        .filter(operator -> {
                            return type.isComparableTo(type, operator);
                        })
                        .toList())
                .containsExactlyInAnyOrder(ComparisonOp.EQ, ComparisonOp.NOT_EQ);
    }

    @Test
    void anIntIsOrderedAgainstARealAndAnAnyValueAgainstAnInt() {
        var integer = new PatternType(Kind.INT, null);
        var real = new PatternType(Kind.REAL, null);
        var any = new PatternType(Kind.ANY, null);

        assertThat(integer.isComparableTo(real, ComparisonOp.LESS)).isTrue();
        assertThat(any.isComparableTo(integer, ComparisonOp.LESS)).isTrue();
    }

    @Test
    void anIntIsTheOnlyValueAssignedToAnotherKind() {
        var assignable = new ArrayList<String>();
        for (var declared : Kind.concreteValues()) {
            for (var value : Kind.concreteValues()) {
                if (declared.accepts(value)) {
                    assignable.add(value + " to " + declared);
                }
            }
        }

        assertThat(assignable)
                .containsExactlyInAnyOrder(
                        "INT to INT",
                        "INT to REAL",
                        "REAL to REAL",
                        "BOOL to BOOL",
                        "STRING to STRING",
                        "ENUM to ENUM");
    }

    @Test
    void arithmeticOverIntsIsAnIntAndWithARealIsAReal() {
        assertThat(Kind.INT.promotedWithOrNull(Kind.INT)).isEqualTo(Kind.INT);
        assertThat(Kind.INT.promotedWithOrNull(Kind.REAL)).isEqualTo(Kind.REAL);
        assertThat(Kind.REAL.promotedWithOrNull(Kind.INT)).isEqualTo(Kind.REAL);
        assertThat(Kind.REAL.promotedWithOrNull(Kind.REAL)).isEqualTo(Kind.REAL);
    }

    @Test
    void arithmeticWithANonNumericOperandHasNoKind() {
        assertThat(Kind.INT.promotedWithOrNull(Kind.STRING)).isNull();
        assertThat(Kind.BOOL.promotedWithOrNull(Kind.REAL)).isNull();
    }
}
