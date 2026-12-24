/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.typesystem;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ExpressionTypeEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.TypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.AG;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Expression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IfThenElse;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.IndexingSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NavigationSuffixExpression;
import java.util.List;
import org.eclipse.xtext.EcoreUtil2;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class ExpressionTypeEvaluatorTest {

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private ExpressionTypeEvaluatorProvider typeEvaluatorProvider;

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Test
    void anIfThenElseHasTheCommonSupertypeOfItsBranches() {
        var parsedPackage = parse("""
            package test
            class Base {
            }
            class Child : Base {
            }
            class Holder {
                contains child: Child
                contains base: Base
                var flag: bool := false
                var picked: Base := if flag then child else base
            }
            """);

        var base = parsedPackage.classByName("Base").eObject();
        assertType(typeOfOnly(parsedPackage, IfThenElse.class), base, 1, 1);
    }

    @Test
    void anIfThenElseWithANothingBranchIsOptional() {
        var parsedPackage = parse("""
            package test
            class Leaf {
            }
            class Holder {
                contains leaf: Leaf
                var flag: bool := false
                var picked: Leaf[0..1] := if flag then leaf else nothing
                var swapped: Leaf[0..1] := if flag then nothing else leaf
            }
            """);

        var leaf = parsedPackage.classByName("Holder").featureByName("leaf").eObject();
        var conditionals = all(parsedPackage, IfThenElse.class);
        assertThat(conditionals).hasSize(2).allSatisfy(conditional -> {
            assertType(typeEvaluatorProvider.evaluate(conditional), leaf, 0, 1);
        });
    }

    @Test
    void anIfThenElseOverArraysOfOneSizeHasThatSize() {
        var parsedPackage = parse("""
            package test
            class Holder {
                var flag: bool := false
                var second: int[2] := [3, 4]
                var first: int[2] := if flag then second else [5, 6]
            }
            """);

        var intType = builtinSymbolResolver.intDatatype(parsedPackage.getOxstsPackage());
        assertType(typeOfOnly(parsedPackage, IfThenElse.class), intType, 2, 2);
    }

    @Test
    void anIfThenElseOfBooleansInAPropertyIsBoolean() {
        var parsedPackage = parse("""
            package test
            class Holder {
                var number: int := 0
                redefine prop {
                    return EF (if number > 0 then true else false)
                }
            }
            """);

        var boolType = builtinSymbolResolver.boolDatatype(parsedPackage.getOxstsPackage());
        assertType(typeOfOnly(parsedPackage, IfThenElse.class), boolType, 1, 1);
    }

    @Test
    void anIndexingHasTheElementTypeAndOneValue() {
        var parsedPackage = parse("""
            package test
            class Buffer {
                var values: int[3] := [1, 2, 3]
                var first: int := 0
                redefine tran {
                    first := values[0]
                }
            }
            """);

        var intType = builtinSymbolResolver.intDatatype(parsedPackage.getOxstsPackage());
        assertType(typeOfOnly(parsedPackage, IndexingSuffixExpression.class), intType, 1, 1);
    }

    @Test
    void aMemberReadThroughASlotHasTheMemberType() {
        var parsedPackage = parse("""
            package test
            class Worker {
                var done: bool := false
            }
            class Team {
                contains first: Worker
                var queue: Worker[2] := [first, first]
                redefine prop {
                    return EF queue[0].done
                }
            }
            """);

        var boolType = builtinSymbolResolver.boolDatatype(parsedPackage.getOxstsPackage());
        assertType(typeOfOnly(parsedPackage, NavigationSuffixExpression.class), boolType, 1, 1);
    }

    @Test
    void aTemporalOperatorIsBoolean() {
        var parsedPackage = parse("""
            package test
            class Host {
                var value: int := 0
                redefine prop {
                    return (AG value == 0) as bool
                }
            }
            """);

        var boolType = builtinSymbolResolver.boolDatatype(parsedPackage.getOxstsPackage());
        assertType(typeOfOnly(parsedPackage, AG.class), boolType, 1, 1);
    }

    @Test
    void aPatternCallIsBoolean() {
        var parsedPackage = parse("""
            package test
            class Node {
                refers weight: int = 1
            }
            pred heavy(node: Node) {
                weight(node) > 1
            }
            class Holder {
                contains node: Node
                refers loaded: bool = heavy(node)
            }
            """);

        var boolType = builtinSymbolResolver.boolDatatype(parsedPackage.getOxstsPackage());
        assertType(typeOfOnly(parsedPackage, CallSuffixExpression.class), boolType, 1, 1);
    }

    @Test
    void aSizeFromABindingIsPerInstanceEvenWhereTheBindingIsOne() {
        var parsedPackage = parse("""
            package test
            class Store {
                refers capacity: int = 1
                var slots: int[capacity] := [0, ...]
                tran put(value: int) {
                    slots[0] := value
                }
            }
            """);

        var slots =
                all(parsedPackage, IndexingSuffixExpression.class).getFirst().getPrimary();
        var range = typeEvaluatorProvider.evaluate(slots).getRange();
        assertThat(range.isPerInstance()).isTrue();
        assertThat(range.isBounded()).isTrue();
        assertThat(range.getLowerBound()).isEqualTo(1);
    }

    private WrappedOxstsPackage parse(String source) {
        var parsedPackage = parseHelper.parse(source);
        parsedPackage.assertNoResourceErrors();
        return parsedPackage;
    }

    private static <T extends Expression> List<T> all(WrappedOxstsPackage parsedPackage, Class<T> type) {
        return EcoreUtil2.getAllContentsOfType(parsedPackage.getOxstsPackage(), type);
    }

    private TypeEvaluation typeOfOnly(WrappedOxstsPackage parsedPackage, Class<? extends Expression> type) {
        var expressions = all(parsedPackage, type);
        assertThat(expressions).hasSize(1);
        return typeEvaluatorProvider.evaluate(expressions.getFirst());
    }

    private static void assertType(TypeEvaluation type, DomainDeclaration domain, long lowerBound, long upperBound) {
        assertThat(type.getDomain()).isSameAs(domain);
        assertThat(type.getRange().getLowerBound()).isEqualTo(lowerBound);
        assertThat(type.getRange().getUpperBound()).isEqualTo(upperBound);
    }
}
