/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternClauseAnalyzer;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType.Kind;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Conjunction;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAggregation;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternComparison;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference;
import java.util.List;
import java.util.Map;
import org.eclipse.xtext.EcoreUtil2;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class PatternClauseAnalyzerTest {

    private static final String CELLS = """
            package test

            class Cell {
                refers content: any
                refers backup: any
                refers weight: int = 1
                refers ratio: real = 0.5
                refers neighbours: Cell[0..*]
            }
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private PatternClauseAnalyzer patternClauseAnalyzer;

    @Test
    void aClauseWithoutAnAnyReadHasOneVariant() {
        var readKinds = readKindsOf("""
                pred cell(cell: Cell) {
                    Cell(cell)
                }
                """);

        assertThat(readKinds).containsExactly(List.of());
    }

    @Test
    void anAnyReadIntoAnUntypedVariableHasAVariantPerConcreteKind() {
        var readKinds = readKindsOf("""
                pred held(cell: Cell) {
                    content(cell, value)
                }
                """);

        assertThat(readKinds)
                .containsExactly(
                        List.of(Kind.INT),
                        List.of(Kind.REAL),
                        List.of(Kind.BOOL),
                        List.of(Kind.STRING),
                        List.of(Kind.ENUM));
    }

    @Test
    void anAnyReadIntoATypedParameterHasTheVariantOfItsType() {
        var readKinds = readKindsOf("""
                pred whole(cell: Cell, value: int) {
                    content(cell, value)
                }
                """);

        assertThat(readKinds).containsExactly(List.of(Kind.INT));
    }

    @Test
    void anAnyReadInAnOrderedComparisonHasTheNumericVariants() {
        var readKinds = readKindsOf("""
                pred above(cell: Cell) {
                    content(cell) > 1
                }
                """);

        assertThat(readKinds).containsExactly(List.of(Kind.INT), List.of(Kind.REAL));
    }

    @Test
    void twoAnyReadsIntoOneVariableAgreeOnItsKind() {
        var readKinds = readKindsOf("""
                pred mirrored(cell: Cell) {
                    content(cell, value)
                    backup(cell, value)
                }
                """);

        assertThat(readKinds)
                .containsExactly(
                        List.of(Kind.INT, Kind.INT),
                        List.of(Kind.REAL, Kind.REAL),
                        List.of(Kind.BOOL, Kind.BOOL),
                        List.of(Kind.STRING, Kind.STRING),
                        List.of(Kind.ENUM, Kind.ENUM));
    }

    @Test
    void anAnyReadComparedByEqualityToANumberHasTheNumericVariants() {
        var readKinds = readKindsOf("""
                pred one(cell: Cell) {
                    content(cell) == 1
                }
                """);

        assertThat(readKinds).containsExactly(List.of(Kind.INT), List.of(Kind.REAL));
    }

    @Test
    void anAnyReadComparedByInequalityToANumberHasAVariantPerConcreteKind() {
        var readKinds = readKindsOf("""
                pred notOne(cell: Cell) {
                    content(cell) != 1
                }
                """);

        assertThat(readKinds)
                .containsExactly(
                        List.of(Kind.INT),
                        List.of(Kind.REAL),
                        List.of(Kind.BOOL),
                        List.of(Kind.STRING),
                        List.of(Kind.ENUM));
    }

    @Test
    void anAnyValueInArithmeticHasTheNumericVariants() {
        var readKinds = readKindsOf("""
                pred doubled(cell: Cell) {
                    content(cell, value)
                    value * 2 != 0
                }
                """);

        assertThat(readKinds).containsExactly(List.of(Kind.INT), List.of(Kind.REAL));
    }

    @Test
    void anAnyValueUnderASignHasTheNumericVariants() {
        var readKinds = readKindsOf("""
                pred negated(cell: Cell) {
                    content(cell, value)
                    0 != -value
                }
                """);

        assertThat(readKinds).containsExactly(List.of(Kind.INT), List.of(Kind.REAL));
    }

    @Test
    void anAnyValueAssignedToAnIntHasOnlyTheIntVariant() {
        var readKinds = readKindsOf("""
                pred whole(cell: Cell, result: int) {
                    content(cell, value)
                    result == value
                }
                """);

        assertThat(readKinds).containsExactly(List.of(Kind.INT));
    }

    @Test
    void aPresenceTestOfAnAnyFeatureReadsItsValue() {
        var readKinds = readKindsOf("""
                pred filled(cell: Cell) {
                    content(cell) != nothing
                }
                """);

        assertThat(readKinds)
                .containsExactly(
                        List.of(Kind.INT),
                        List.of(Kind.REAL),
                        List.of(Kind.BOOL),
                        List.of(Kind.STRING),
                        List.of(Kind.ENUM));
    }

    @Test
    void anAbsenceTestOfAnAnyFeatureReadsNoValue() {
        var readKinds = readKindsOf("""
                pred empty(cell: Cell) {
                    Cell(cell)
                    content(cell) == nothing
                }
                """);

        assertThat(readKinds).containsExactly(List.of());
    }

    @Test
    void aNegatedAnyReadHasNoVariant() {
        var readKinds = readKindsOf("""
                pred unfilled(cell: Cell) {
                    Cell(cell)
                    !content(cell, _)
                }
                """);

        assertThat(readKinds).containsExactly(List.of());
    }

    @Test
    void aNegatedAnyReadNamingAVariableUsedNowhereElseReadsLikeAnUnderscore() {
        var readKinds = readKindsOf("""
                pred unbacked(cell: Cell) {
                    content(cell) > 1
                    !backup(cell, _old)
                }
                """);

        assertThat(readKinds).containsExactly(List.of(Kind.INT), List.of(Kind.REAL));
    }

    @Test
    void onlyANegatedReadOfTheValueOfAnAnyFeatureIsANegatedAnyRead() {
        var pattern = patternNamed("""
                pred unfilled(cell: Cell) {
                    Cell(cell)
                    !content(cell, _)
                    !content(cell)
                    !weight(cell, _)
                }
                """, "unfilled");
        var literals = pattern.getBodies().getFirst().getLiterals();

        assertThat(literals)
                .extracting(literal -> {
                    return patternClauseAnalyzer.isNegatedAnyRead((PatternAtom) literal);
                })
                .containsExactly(false, true, false, false);
    }

    @Test
    void eachVariantGivesAReadValueTheKindOfItsRead() {
        var pattern = patternNamed("""
                pred held(cell: Cell) {
                    content(cell, value)
                }
                """, "held");
        var clause = pattern.getBodies().getFirst();
        var variants = patternClauseAnalyzer.variantsOf(clause);

        assertThat(variants)
                .extracting(variant -> {
                    return variant.kinds().get(variableNamed(clause, "value"));
                })
                .containsExactly(Kind.INT, Kind.REAL, Kind.BOOL, Kind.STRING, Kind.ENUM);
        assertThat(variants).allSatisfy(variant -> {
            assertThat(variant.kinds()).containsEntry(variableNamed(clause, "cell"), Kind.NODE);
        });
    }

    @Test
    void theColumnOfAnAnyValueIsTheKindReadInTheVariant() {
        var pattern = patternNamed("""
                pred held(cell: Cell) {
                    content(cell, value)
                    weight(cell, amount)
                }
                """, "held");
        var literals = pattern.getBodies().getFirst().getLiterals();
        var content = (PatternAtom) literals.get(0);
        var value = content.getArguments().get(1);
        var amount = ((PatternAtom) literals.get(1)).getArguments().get(1);

        assertThat(patternClauseAnalyzer.columnOrNull(value, Map.of()))
                .extracting(PatternType::kind)
                .isEqualTo(Kind.ANY);
        assertThat(patternClauseAnalyzer.columnOrNull(value, Map.of(content, Kind.STRING)))
                .extracting(PatternType::kind)
                .isEqualTo(Kind.STRING);
        assertThat(patternClauseAnalyzer.columnOrNull(amount, Map.of()))
                .extracting(PatternType::kind)
                .isEqualTo(Kind.INT);
    }

    @Test
    void aValueThatIsNoNumberIsComparedWithANumberAcrossKinds() {
        var pattern = patternNamed("""
                pred notOne(cell: Cell) {
                    content(cell, value)
                    value != 1
                }
                """, "notOne");
        var clause = pattern.getBodies().getFirst();
        var comparison = (PatternComparison) clause.getLiterals().get(1);

        assertThat(patternClauseAnalyzer.variantsOf(clause))
                .extracting(variant -> {
                    return patternClauseAnalyzer.comparesAcrossKinds(comparison, variant);
                })
                .containsExactly(false, false, true, true, true);
    }

    @Test
    void theSharedVariablesOfAnAggregationAreTheVariablesItTakesFromOutside() {
        var pattern = patternNamed("""
                pred crowded(cell: Cell) {
                    neighbours(cell, first)
                    count { neighbours(first, other) } > 1
                    count { neighbours(cell, other) } > 1
                }
                """, "crowded");
        var clause = pattern.getBodies().getFirst();
        var fromVariable = (PatternComparison) clause.getLiterals().get(1);
        var fromParameter = (PatternComparison) clause.getLiterals().get(2);

        assertThat(patternClauseAnalyzer.sharedVariablesOf((PatternAggregation) fromVariable.getLeft()))
                .containsExactly(variableNamed(clause, "first"));
        assertThat(patternClauseAnalyzer.sharedVariablesOf((PatternAggregation) fromParameter.getLeft()))
                .containsExactly(pattern.getParameters().getFirst());
    }

    @Test
    void anEqualityOfInstancesBindsTheUnboundSide() {
        var pattern = patternNamed("""
                pred same(cell: Cell) {
                    neighbours(cell, first)
                    first == second
                }
                """, "same");

        var clause = pattern.getBodies().getFirst();

        assertThat(patternClauseAnalyzer.analyze(clause).bound()).contains(variableNamed(clause, "second"));
    }

    @Test
    void aPresenceTestBindsTheHolderAndAnAbsenceTestDoesNot() {
        var presence = patternNamed("""
                pred weighed(cell: Cell) {
                    Cell(cell)
                    weight(other) != nothing
                }
                """, "weighed");
        var absence = patternNamed("""
                pred unweighed(cell: Cell) {
                    Cell(cell)
                    weight(other) == nothing
                }
                """, "unweighed");

        var presenceClause = presence.getBodies().getFirst();
        var absenceClause = absence.getBodies().getFirst();

        assertThat(patternClauseAnalyzer.analyze(presenceClause).bound())
                .contains(variableNamed(presenceClause, "other"));
        assertThat(patternClauseAnalyzer.analyze(absenceClause).bound())
                .doesNotContain(variableNamed(absenceClause, "other"));
    }

    @Test
    void aDataParameterThatSomeBlockLeavesUnboundIsAnInput() {
        var pattern = patternNamed("""
                pred ranged(cell: Cell, low: int, high: int) {
                    weight(cell, low)
                    weight(cell) < high
                } or {
                    weight(cell, low)
                    high == low
                }
                """, "ranged");

        assertThat(patternClauseAnalyzer.inputsOf(pattern))
                .containsExactly(pattern.getParameters().get(2));
    }

    @Test
    void aParameterPassedOnlyAsTheInputOfACalleeIsAnInput() {
        var pattern = patternNamed("""
                pred above(cell: Cell, limit: int) {
                    weight(cell) > limit
                }

                pred aboveAll(cell: Cell, limit: int) {
                    above(cell, limit)
                }
                """, "aboveAll");

        assertThat(patternClauseAnalyzer.inputsOf(pattern))
                .containsExactly(pattern.getParameters().get(1));
    }

    @Test
    void anEqualityAssignsAnUnboundDataVariableOnceItsValueIsBound() {
        var pattern = patternNamed("""
                pred shifted(cell: Cell, result: int) {
                    weight(cell, value)
                    result == middle + 1
                    middle == value * 2
                }
                """, "shifted");
        var clause = pattern.getBodies().getFirst();

        assertThat(patternClauseAnalyzer.analyze(clause).assignments().values())
                .extracting(reference -> {
                    return reference.getVariable().getName();
                })
                .containsExactly("middle", "result");
    }

    @Test
    void theKindOfATermFollowsItsAggregationSignAndOperands() {
        var pattern = patternNamed("""
                pred terms(cell: Cell) {
                    0 < count { neighbours(cell, _) }
                    0 < sum { neighbours(cell, other) -> ratio(other) }
                    0 < min { neighbours(cell, other) -> weight(other) }
                    0 < -ratio(cell)
                    0 < content(cell) * 2
                }
                """, "terms");
        var clause = pattern.getBodies().getFirst();
        var types = patternClauseAnalyzer.analyze(clause).types();

        assertThat(clause.getLiterals())
                .extracting(literal -> {
                    return patternClauseAnalyzer
                            .typeOrNull(((PatternComparison) literal).getRight(), types)
                            .kind();
                })
                .containsExactly(Kind.INT, Kind.REAL, Kind.INT, Kind.REAL, Kind.ANY);
    }

    private List<List<Kind>> readKindsOf(String pattern) {
        var parsedPackage = parseHelper.parse(CELLS + pattern);
        parsedPackage.assertNoResourceErrors();
        var declaration = parsedPackage.getOxstsPackage().getDeclarations().stream()
                .filter(PatternDeclaration.class::isInstance)
                .map(PatternDeclaration.class::cast)
                .findFirst()
                .orElseThrow();
        return patternClauseAnalyzer.variantsOf(declaration.getBodies().getFirst()).stream()
                .map(variant -> {
                    return List.copyOf(variant.readKinds().values());
                })
                .toList();
    }

    private PatternDeclaration patternNamed(String patterns, String name) {
        var parsedPackage = parseHelper.parse(CELLS + patterns);
        parsedPackage.assertNoResourceErrors();
        return parsedPackage.getOxstsPackage().getDeclarations().stream()
                .filter(PatternDeclaration.class::isInstance)
                .map(PatternDeclaration.class::cast)
                .filter(declaration -> {
                    return declaration.getName().equals(name);
                })
                .findFirst()
                .orElseThrow();
    }

    private static NamedElement variableNamed(Conjunction clause, String name) {
        return EcoreUtil2.eAllOfType(clause, PatternVariableReference.class).stream()
                .map(PatternVariableReference::getVariable)
                .filter(variable -> {
                    return name.equals(variable.getName());
                })
                .findFirst()
                .orElseThrow();
    }
}
