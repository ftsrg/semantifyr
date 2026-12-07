/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.typesystem;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.expression.RangeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ExpressionTypeEvaluatorProvider;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.ImmutableTypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.NothingTypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.TypeCompatibility;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.typesystem.TypeEvaluation;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOp;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ComparisonOperator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.DomainDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.RecordDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.TypeSpecification;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.VariableDeclaration;
import java.util.List;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@InjectWithOxsts
public class TypeCompatibilityTest {

    private static final String COMPARISONS = """
            package test
            record Point {
                var x: int := 0
            }
            enum Color {
                Red,
            }
            class Counter {
                var count: int := 0
                prop same(): bool {
                    return count == count
                }
                prop below(): bool {
                    return count < count
                }
            }
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private TypeCompatibility typeCompatibility;

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    @Inject
    private ExpressionTypeEvaluatorProvider typeEvaluatorProvider;

    @Test
    void anyIsSupertypeOfEveryPrimitive() {
        var parsedPackage = parse("""
            package test
            class Counter { var count: int := 0 }
            """);
        var context = parsedPackage.getOxstsPackage();

        var anyType = typeOf(builtinSymbolResolver.anyDatatype(context));
        var intType = typeOf(builtinSymbolResolver.intDatatype(context));
        var boolType = typeOf(builtinSymbolResolver.boolDatatype(context));
        var realType = typeOf(builtinSymbolResolver.realDatatype(context));

        assertThat(typeCompatibility.isAssignable(anyType, intType, context)).isTrue();
        assertThat(typeCompatibility.isAssignable(anyType, boolType, context)).isTrue();
        assertThat(typeCompatibility.isAssignable(anyType, realType, context)).isTrue();
    }

    @Test
    void anyOfOneValueTakesNoArray() {
        var parsedPackage = parse("""
            package test
            class Leaf {
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var anyOfOne = typeOf(builtinSymbolResolver.anyDatatype(context), range("1", "1"));
        var intArray = typeOf(builtinSymbolResolver.intDatatype(context), range("2", "2"));

        assertThat(typeCompatibility.isAssignable(anyOfOne, intArray, context)).isFalse();
    }

    @Test
    void intNotAssignableToBool() {
        var parsedPackage = parse("""
            package test
            class Counter { var count: int := 0 }
            """);
        var context = parsedPackage.getOxstsPackage();

        var intType = typeOf(builtinSymbolResolver.intDatatype(context));
        var boolType = typeOf(builtinSymbolResolver.boolDatatype(context));

        assertThat(typeCompatibility.isAssignable(boolType, intType, context)).isFalse();
        assertThat(typeCompatibility.isAssignable(intType, boolType, context)).isFalse();
    }

    @Test
    void subclassAssignableToSuperclass() {
        var parsedPackage = parse("""
            package test
            class Vehicle { }
            class Car : Vehicle { }
            class SportsCar : Car { }
            """);
        var context = parsedPackage.getOxstsPackage();
        var vehicle = typeOf(parsedPackage.classByName("Vehicle").eObject());
        var car = typeOf(parsedPackage.classByName("Car").eObject());
        var sportsCar = typeOf(parsedPackage.classByName("SportsCar").eObject());

        assertThat(typeCompatibility.isAssignable(vehicle, car, context))
                .as("Car should be assignable to Vehicle (direct supertype)")
                .isTrue();
        assertThat(typeCompatibility.isAssignable(vehicle, sportsCar, context))
                .as("SportsCar should be assignable to Vehicle (transitive supertype)")
                .isTrue();
        assertThat(typeCompatibility.isAssignable(car, sportsCar, context))
                .as("SportsCar should be assignable to Car")
                .isTrue();

        // Reverse direction should fail.
        assertThat(typeCompatibility.isAssignable(car, vehicle, context))
                .as("Vehicle should NOT be assignable to Car")
                .isFalse();
        assertThat(typeCompatibility.isAssignable(sportsCar, vehicle, context))
                .as("Vehicle should NOT be assignable to SportsCar")
                .isFalse();
    }

    @Test
    void featureSubsetChainIsAssignable() {
        var parsedPackage = parse("""
            package test
            class Item { }
            class Holder {
                features allItems: Item[0..*]
                contains priority: Item[1] subsets allItems
                contains veryImportant: Item[1] subsets priority
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var all = typeOf(
                parsedPackage.classByName("Holder").featureByName("allItems").eObject());
        var priority = typeOf(
                parsedPackage.classByName("Holder").featureByName("priority").eObject());
        var important = typeOf(parsedPackage
                .classByName("Holder")
                .featureByName("veryImportant")
                .eObject());

        // Subset chain: veryImportant -> priority -> allItems.
        assertThat(typeCompatibility.isAssignable(all, priority, context)).isTrue();
        assertThat(typeCompatibility.isAssignable(all, important, context))
                .as("veryImportant should be assignable to allItems transitively")
                .isTrue();
        assertThat(typeCompatibility.isAssignable(priority, important, context)).isTrue();

        // Reverse is not allowed.
        assertThat(typeCompatibility.isAssignable(important, priority, context)).isFalse();
    }

    @Test
    void dataFeatureUnwrapsToUnderlyingType() {
        var parsedPackage = parse("""
            package test
            class Buffer {
                refers size: int = 3
                var capacity: int := size
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var intType = typeOf(builtinSymbolResolver.intDatatype(context));
        var sizeExpression =
                parsedPackage.classByName("Buffer").variableByName("capacity").initializer();
        var sizeType = typeEvaluatorProvider.evaluate(sizeExpression);

        // `size` types as the feature; unwrap should make it int-compatible.
        assertThat(typeCompatibility.isAssignable(intType, sizeType, context))
                .as("`size` (feature-typed as int) should be assignable to int")
                .isTrue();
        assertThat(typeCompatibility.isNumeric(sizeType, context))
                .as("`size` should be numeric via data-feature unwrap")
                .isTrue();
    }

    @Test
    void unrelatedClassesNotAssignable() {
        var parsedPackage = parse("""
            package test
            class Vehicle { }
            class Plant { }
            """);
        var context = parsedPackage.getOxstsPackage();
        var vehicle = typeOf(parsedPackage.classByName("Vehicle").eObject());
        var plant = typeOf(parsedPackage.classByName("Plant").eObject());

        assertThat(typeCompatibility.isAssignable(vehicle, plant, context)).isFalse();
        assertThat(typeCompatibility.isAssignable(plant, vehicle, context)).isFalse();
    }

    @Test
    void numericPredicateMatchesIntRealAny() {
        var parsedPackage = parse("""
            package test
            class Counter { var count: int := 0 }
            """);
        var context = parsedPackage.getOxstsPackage();

        assertThat(typeCompatibility.isNumeric(typeOf(builtinSymbolResolver.intDatatype(context)), context))
                .isTrue();
        assertThat(typeCompatibility.isNumeric(typeOf(builtinSymbolResolver.realDatatype(context)), context))
                .isTrue();
        assertThat(typeCompatibility.isNumeric(typeOf(builtinSymbolResolver.anyDatatype(context)), context))
                .isTrue();
        assertThat(typeCompatibility.isNumeric(typeOf(builtinSymbolResolver.boolDatatype(context)), context))
                .isFalse();
        assertThat(typeCompatibility.isNumeric(typeOf(builtinSymbolResolver.stringDatatype(context)), context))
                .isFalse();
    }

    @Test
    void booleanPredicateMatchesBoolAny() {
        var parsedPackage = parse("""
            package test
            class Counter { var count: int := 0 }
            """);
        var context = parsedPackage.getOxstsPackage();

        assertThat(typeCompatibility.isBoolean(typeOf(builtinSymbolResolver.boolDatatype(context)), context))
                .isTrue();
        assertThat(typeCompatibility.isBoolean(typeOf(builtinSymbolResolver.anyDatatype(context)), context))
                .isTrue();
        assertThat(typeCompatibility.isBoolean(typeOf(builtinSymbolResolver.intDatatype(context)), context))
                .isFalse();
    }

    @ParameterizedTest
    @CsvSource({
        "0, *, 1, 1, true",
        "0, 1, 1, 1, true",
        "0, *, 0, 1, true",
        "1, 1, 1, 1, true",
        "3, 3, 3, 3, true",
        "1, 1, 0, *, false",
        "1, 1, 0, 1, false",
        "3, 3, 2, 2, false",
    })
    void aMultiplicityTakesOnlyANarrowerOne(
            String assigneeLower, String assigneeUpper, String assignedLower, String assignedUpper, boolean expected) {
        var parsedPackage = parse("""
            package test
            class Leaf {
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var leaf = parsedPackage.classByName("Leaf").eObject();

        var assignee = typeOf(leaf, range(assigneeLower, assigneeUpper));
        var assigned = typeOf(leaf, range(assignedLower, assignedUpper));

        assertThat(typeCompatibility.isAssignable(assignee, assigned, context)).isEqualTo(expected);
    }

    @Test
    void enumValuesAreComparableButNotNumeric() {
        var parsedPackage = parse("""
            package test
            enum Color {
                Red,
                Green,
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var color = typeOf(parsedPackage.enumByName("Color").eObject());

        assertThat(typeCompatibility.isComparable(color, color, context)).isTrue();
        assertThat(typeCompatibility.isNumeric(color, context)).isFalse();
    }

    @Test
    void featuresAreComparableExactlyWhereTheirClassesAre() {
        var parsedPackage = parse("""
            package test
            class Event {
            }
            class Other {
            }
            class Component {
                contains ping: Event
                contains pong: Event
                contains other: Other
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var component = parsedPackage.classByName("Component");
        var ping = typeOf(component.featureByName("ping").eObject());
        var pong = typeOf(component.featureByName("pong").eObject());
        var other = typeOf(component.featureByName("other").eObject());

        assertThat(typeCompatibility.isComparable(ping, pong, context)).isTrue();
        assertThat(typeCompatibility.isComparable(ping, other, context)).isFalse();
    }

    @Test
    void aRecordIsAssignableAndComparableOnlyWithItsOwnType() {
        var parsedPackage = parse("""
            package test
            record Point {
                var x: int := 0
            }
            record Size {
                var x: int := 0
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var point = typeOf(declaration(parsedPackage, RecordDeclaration.class, "Point"));
        var size = typeOf(declaration(parsedPackage, RecordDeclaration.class, "Size"));
        var intType = typeOf(builtinSymbolResolver.intDatatype(context));

        assertThat(typeCompatibility.isAssignable(point, point, context)).isTrue();
        assertThat(typeCompatibility.isAssignable(point, size, context)).isFalse();
        assertThat(typeCompatibility.isComparable(point, point, context)).isTrue();
        assertThat(typeCompatibility.isComparable(point, intType, context)).isFalse();
    }

    @Test
    void aFeatureTypedValueIsAssignableToItsClassWhereItsMultiplicityFits() {
        var parsedPackage = parse("""
            package test
            class Worker {
            }
            class Holder {
                contains workers: Worker[0..*]
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var worker = parsedPackage.classByName("Worker").eObject();
        var workers =
                parsedPackage.classByName("Holder").featureByName("workers").eObject();

        var currentWorker = typeOf(workers, RangeEvaluation.OPTIONAL);
        assertThat(typeCompatibility.isAssignable(typeOf(worker, RangeEvaluation.OPTIONAL), currentWorker, context))
                .isTrue();
        assertThat(typeCompatibility.isAssignable(typeOf(worker, RangeEvaluation.ONE), currentWorker, context))
                .isFalse();
    }

    @Test
    void aValueOfARedefinitionWithoutSubsetsIsAssignableToTheSupersetOfTheRedefinedFeature() {
        var parsedPackage = parse("""
            package test
            class Item {
            }
            class SpecialItem : Item {
            }
            class Holder {
                contains items: Item[0..*]
                contains first: Item[1] subsets items
            }
            class Omitted : Holder {
                redefine contains first: SpecialItem[1]
                contains other: Item
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var pick = typeOf(
                parsedPackage.classByName("Holder").featureByName("items").eObject(), RangeEvaluation.OPTIONAL);
        var omitted = parsedPackage.classByName("Omitted");

        assertThat(typeCompatibility.isAssignable(
                        pick, typeOf(omitted.featureByName("first").eObject()), context))
                .isTrue();
        assertThat(typeCompatibility.isAssignable(
                        pick, typeOf(omitted.featureByName("other").eObject()), context))
                .isFalse();
    }

    @Test
    void arraysOfDifferentSizesAreNotJoinable() {
        var parsedPackage = parse("""
            package test
            class Holder {
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var intDatatype = builtinSymbolResolver.intDatatype(context);

        var two = typeOf(intDatatype, RangeEvaluation.of(2));
        var three = typeOf(intDatatype, RangeEvaluation.of(3));
        assertThat(typeCompatibility.isJoinable(three, two, context)).isFalse();
        assertThat(typeCompatibility.isJoinable(two, two, context)).isTrue();
    }

    @Test
    void anArrayIsABoundedNumberOfSlotsAboveOne() {
        var parsedPackage = parse("""
            package test
            class Worker {
            }
            class Team {
                refers capacity: int
                refers one: int = 1
                var single: int := 0
                var exactlyOne: int[1] := [0]
                var optional: Worker[0..1] := nothing
                var unbounded: int[] := [0]
                var pair: int[2] := [0, 0]
                var bound: int[capacity] := [0, ...]
                var boundOfOne: int[one] := [0, ...]
                var optionalSlots: int[0..capacity] := [0, ...]
                tran stepAll(all: Worker[0..*]) {
                }
                tran stepOne(maybe: Worker[0..1]) {
                }
            }
            """);

        for (var name : List.of("single", "exactlyOne", "optional", "unbounded", "all", "maybe")) {
            assertThat(typeCompatibility.isArray(typeSpecification(parsedPackage, name)))
                    .as(name)
                    .isFalse();
        }
        for (var name : List.of("pair", "bound", "boundOfOne", "optionalSlots")) {
            assertThat(typeCompatibility.isArray(typeSpecification(parsedPackage, name)))
                    .as(name)
                    .isTrue();
        }
    }

    @Test
    void onlyAnArrayOfDataOrEnumValuesIsAValueArray() {
        var parsedPackage = parse("""
            package test
            enum Color {
                Red,
                Green,
            }
            class Worker {
            }
            class Team {
                contains workers: Worker[0..*]
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var intDatatype = builtinSymbolResolver.intDatatype(context);
        var pair = RangeEvaluation.of(2);

        assertThat(typeCompatibility.isValueArray(typeOf(intDatatype, pair))).isTrue();
        assertThat(typeCompatibility.isValueArray(typeOf(intDatatype, RangeEvaluation.perInstance(1))))
                .isTrue();
        assertThat(typeCompatibility.isValueArray(
                        typeOf(parsedPackage.enumByName("Color").eObject(), pair)))
                .isTrue();
        assertThat(typeCompatibility.isValueArray(typeOf(intDatatype, RangeEvaluation.ONE)))
                .isFalse();
        assertThat(typeCompatibility.isValueArray(
                        typeOf(parsedPackage.classByName("Worker").eObject(), pair)))
                .isFalse();
        var workers = parsedPackage.classByName("Team").featureByName("workers").eObject();
        assertThat(typeCompatibility.isValueArray(typeOf(workers, pair))).isFalse();
    }

    @Test
    void arraysOfClassesAndOfFeaturesAreAssignableSlotForSlot() {
        var parsedPackage = parse("""
            package test
            class Worker {
            }
            class Team {
                contains workers: Worker[0..*]
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var worker = parsedPackage.classByName("Worker").eObject();
        var workers = parsedPackage.classByName("Team").featureByName("workers").eObject();
        var intDatatype = builtinSymbolResolver.intDatatype(context);

        assertThat(typeCompatibility.isAssignable(
                        typeOf(workers, RangeEvaluation.of(1, 2)), typeOf(worker, RangeEvaluation.of(2)), context))
                .isTrue();
        assertThat(typeCompatibility.isAssignable(
                        typeOf(intDatatype, RangeEvaluation.of(2)),
                        typeOf(intDatatype, RangeEvaluation.of(2)),
                        context))
                .isTrue();
    }

    @Test
    void anArrayOfABindingSizeTakesOnlyAnArray() {
        var parsedPackage = parse("""
            package test
            class Store {
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var intDatatype = builtinSymbolResolver.intDatatype(context);
        var bound = typeOf(intDatatype, RangeEvaluation.perInstance(1));
        var boundAdmittingNothing = typeOf(intDatatype, RangeEvaluation.perInstance(0));

        assertThat(typeCompatibility.isAssignable(bound, bound, context)).isTrue();
        assertThat(typeCompatibility.isAssignable(
                        boundAdmittingNothing, typeOf(intDatatype, RangeEvaluation.of(2)), context))
                .isTrue();
        assertThat(typeCompatibility.isAssignable(bound, typeOf(intDatatype), context))
                .isFalse();
        assertThat(typeCompatibility.isAssignable(bound, boundAdmittingNothing, context))
                .isFalse();
    }

    @Test
    void nothingFitsAnOptionalValueButNoArray() {
        var parsedPackage = parse("""
            package test
            class Store {
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var intDatatype = builtinSymbolResolver.intDatatype(context);

        assertThat(typeCompatibility.isAssignable(
                        typeOf(intDatatype, RangeEvaluation.OPTIONAL), NothingTypeEvaluation.Instance, context))
                .isTrue();
        assertThat(typeCompatibility.isAssignable(
                        typeOf(intDatatype, RangeEvaluation.of(0, 3)), NothingTypeEvaluation.Instance, context))
                .isFalse();
        assertThat(typeCompatibility.isAssignable(
                        typeOf(intDatatype, RangeEvaluation.perInstance(0)), NothingTypeEvaluation.Instance, context))
                .isFalse();
    }

    @Test
    void aSlotOfAnArrayWhoseLowerBoundIsZeroAdmitsNothing() {
        var parsedPackage = parse("""
            package test
            class Item {
            }
            """);
        var item = parsedPackage.classByName("Item").eObject();
        var slot = typeOf(item);

        for (var array :
                List.of(typeOf(item, RangeEvaluation.of(0, 2)), typeOf(item, RangeEvaluation.perInstance(0)))) {
            var written = typeCompatibility.asWrittenSlot(slot, array);
            assertThat(written.getDomain()).isSameAs(item);
            assertThat(written.getRange()).isEqualTo(RangeEvaluation.OPTIONAL);
        }
        for (var array : List.of(typeOf(item, RangeEvaluation.of(2)), typeOf(item, RangeEvaluation.perInstance(1)))) {
            assertThat(typeCompatibility.asWrittenSlot(slot, array)).isSameAs(slot);
        }
    }

    @Test
    void aLiteralOfOneValueFillsOnlyAnArrayOfABindingSize() {
        var parsedPackage = parse("""
            package test
            class Store {
                var literal: int[1] := [7]
                var plain: int := 7
            }
            """);
        var context = parsedPackage.getOxstsPackage();
        var intDatatype = builtinSymbolResolver.intDatatype(context);
        var store = parsedPackage.classByName("Store");
        var literal = store.variableByName("literal").initializer();
        var plain = store.variableByName("plain").initializer();
        var literalType = typeEvaluatorProvider.evaluate(literal);
        var bound = typeOf(intDatatype, RangeEvaluation.perInstance(1));

        var filled = typeCompatibility.asArrayOfOne(literal, literalType, bound);
        assertThat(filled.getDomain()).isSameAs(intDatatype);
        assertThat(filled.getRange().isPerInstance()).isTrue();
        assertThat(filled.getRange().getLowerBound()).isEqualTo(1);
        assertThat(typeCompatibility.asArrayOfOne(literal, literalType, typeOf(intDatatype)))
                .isSameAs(literalType);
        assertThat(typeCompatibility.asArrayOfOne(literal, literalType, typeOf(intDatatype, RangeEvaluation.OPTIONAL)))
                .isSameAs(literalType);
        var plainType = typeEvaluatorProvider.evaluate(plain);
        assertThat(typeCompatibility.asArrayOfOne(plain, plainType, bound)).isSameAs(plainType);
    }

    @Test
    void aRecordComparesOnlyByEqualityToARecordOfItsType() {
        var parsedPackage = parse(COMPARISONS);
        var point = typeOf(declaration(parsedPackage, RecordDeclaration.class, "Point"));
        var equality = comparison(parsedPackage, ComparisonOp.EQ);
        var ordering = comparison(parsedPackage, ComparisonOp.LESS);

        assertThat(typeCompatibility.isComparable(point, point, equality)).isTrue();
        assertThat(typeCompatibility.isComparable(point, point, ordering)).isFalse();
        assertThat(typeCompatibility.isComparable(point, NothingTypeEvaluation.Instance, equality))
                .isFalse();
    }

    @Test
    void anArrayComparesOnlyByEqualityToAnArrayOfItsSize() {
        var parsedPackage = parse(COMPARISONS);
        var intDatatype = builtinSymbolResolver.intDatatype(parsedPackage.getOxstsPackage());
        var two = typeOf(intDatatype, RangeEvaluation.of(2));
        var three = typeOf(intDatatype, RangeEvaluation.of(3));
        var bound = typeOf(intDatatype, RangeEvaluation.perInstance(1));
        var equality = comparison(parsedPackage, ComparisonOp.EQ);
        var ordering = comparison(parsedPackage, ComparisonOp.LESS);

        assertThat(typeCompatibility.isComparable(two, two, equality)).isTrue();
        assertThat(typeCompatibility.isComparable(bound, three, equality)).isTrue();
        assertThat(typeCompatibility.isComparable(two, three, equality)).isFalse();
        assertThat(typeCompatibility.isComparable(two, typeOf(intDatatype), equality))
                .isFalse();
        assertThat(typeCompatibility.isComparable(two, two, ordering)).isFalse();
    }

    @Test
    void onlyNumbersAreOrdered() {
        var parsedPackage = parse(COMPARISONS);
        var context = parsedPackage.getOxstsPackage();
        var intType = typeOf(builtinSymbolResolver.intDatatype(context));
        var realType = typeOf(builtinSymbolResolver.realDatatype(context));
        var boolType = typeOf(builtinSymbolResolver.boolDatatype(context));
        var color = typeOf(parsedPackage.enumByName("Color").eObject());
        var equality = comparison(parsedPackage, ComparisonOp.EQ);
        var ordering = comparison(parsedPackage, ComparisonOp.LESS);

        assertThat(typeCompatibility.isComparable(intType, intType, ordering)).isTrue();
        assertThat(typeCompatibility.isComparable(realType, realType, ordering)).isTrue();
        assertThat(typeCompatibility.isComparable(boolType, boolType, ordering)).isFalse();
        assertThat(typeCompatibility.isComparable(color, color, ordering)).isFalse();
        assertThat(typeCompatibility.isComparable(color, color, equality)).isTrue();
        assertThat(typeCompatibility.isComparable(intType, boolType, equality)).isFalse();
    }

    private WrappedOxstsPackage parse(String source) {
        var parsedPackage = parseHelper.parse(source);
        parsedPackage.assertNoResourceErrors();
        return parsedPackage;
    }

    private TypeEvaluation typeOf(EObject domain) {
        return new ImmutableTypeEvaluation((DomainDeclaration) domain);
    }

    private static TypeEvaluation typeOf(DomainDeclaration domain, RangeEvaluation range) {
        return new ImmutableTypeEvaluation(domain, range);
    }

    private static RangeEvaluation range(String lowerBound, String upperBound) {
        return RangeEvaluation.of(
                Long.parseLong(lowerBound),
                "*".equals(upperBound) ? RangeEvaluation.INFINITY : Long.parseLong(upperBound));
    }

    private static <T extends NamedElement> T declaration(
            WrappedOxstsPackage parsedPackage, Class<T> type, String name) {
        return EcoreUtil2.getAllContentsOfType(parsedPackage.getOxstsPackage(), type).stream()
                .filter(declaration -> {
                    return name.equals(declaration.getName());
                })
                .findFirst()
                .orElseThrow();
    }

    private static ComparisonOperator comparison(WrappedOxstsPackage parsedPackage, ComparisonOp op) {
        return EcoreUtil2.getAllContentsOfType(parsedPackage.getOxstsPackage(), ComparisonOperator.class).stream()
                .filter(comparison -> {
                    return comparison.getOp() == op;
                })
                .findFirst()
                .orElseThrow();
    }

    private static TypeSpecification typeSpecification(WrappedOxstsPackage parsedPackage, String name) {
        var variables = EcoreUtil2.getAllContentsOfType(parsedPackage.getOxstsPackage(), VariableDeclaration.class);
        for (var variable : variables) {
            if (name.equals(variable.getName())) {
                return variable.getTypeSpecification();
            }
        }
        return declaration(parsedPackage, ParameterDeclaration.class, name).getTypeSpecification();
    }
}
