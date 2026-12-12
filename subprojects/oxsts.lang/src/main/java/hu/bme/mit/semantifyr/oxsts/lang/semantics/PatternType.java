/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.semantics;

import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import java.util.Arrays;
import java.util.List;

public record PatternType(Kind kind, DomainDeclaration domain) {

    public enum Kind {
        NODE,
        INT,
        REAL,
        BOOL,
        STRING,
        ENUM,
        ANY,
        ;

        public static List<Kind> concreteValues() {
            return Arrays.stream(values())
                    .filter(kind -> {
                        return kind != NODE && kind != ANY;
                    })
                    .toList();
        }

        public boolean isNumeric() {
            return this == INT || this == REAL;
        }

        public Kind promotedWithOrNull(Kind other) {
            if (this == INT && other == INT) {
                return INT;
            }
            if (isNumeric() && other.isNumeric()) {
                return REAL;
            }
            return null;
        }

        public boolean accepts(Kind value) {
            return this == value || this == REAL && value == INT;
        }
    }

    public boolean isNode() {
        return kind == Kind.NODE;
    }

    public boolean admitsNumeric() {
        return kind.isNumeric() || kind == Kind.ANY;
    }

    public String describe() {
        if (isNode()) {
            return "an instance";
        }
        return "a value of '%s'".formatted(domain.getName());
    }

    public boolean agrees(PatternType other) {
        if (kind == Kind.ANY || other.kind() == Kind.ANY || isNode() && other.isNode()) {
            return true;
        }
        return kind == other.kind() && (kind != Kind.ENUM || domain == other.domain());
    }

    public boolean isComparableTo(PatternType other, ComparisonOp op) {
        if (admitsNumeric() && other.admitsNumeric()) {
            return true;
        }
        var equality = op == ComparisonOp.EQ || op == ComparisonOp.NOT_EQ;
        return equality && agrees(other);
    }
}
