/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.library.builtin.BuiltinSymbolResolver;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType.Kind;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternTypeResolver.Parameter;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class PatternTypeResolverTest {

    private static final String NODES = """
            package test

            class Node {
                refers weight: int = 1
                refers active: bool = true
                refers anything: any = 1
                refers weights: int[0..*]
            }

            class Holder {
                contains node: Node {
                    refers extra: int = 1
                }

                derived refers heavy: Node[0..*] {
                    node(self, heavy)
                }

                error pred above(limit: int) {
                    weight(node, limit)
                }
            }

            global reference limit: int = 3

            pred heavier(node: Node, bound: int) {
                weight(node, bound)
            }
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private PatternTypeResolver patternTypeResolver;

    @Inject
    private BuiltinSymbolResolver builtinSymbolResolver;

    private WrappedOxstsPackage parsedPackage;

    private PatternType node;

    private PatternType holder;

    private PatternType integer;

    @BeforeEach
    void parseNodes() {
        parsedPackage = parseHelper.parse(NODES);
        parsedPackage.assertNoResourceErrors();
        node = new PatternType(Kind.NODE, parsedPackage.classByName("Node").eObject());
        holder = new PatternType(Kind.NODE, parsedPackage.classByName("Holder").eObject());
        integer = new PatternType(Kind.INT, builtinSymbolResolver.intDatatype(parsedPackage.getOxstsPackage()));
    }

    @Test
    void aClassIsARelationOfOneInstance() {
        var nodeClass = parsedPackage.classByName("Node").eObject();

        assertThat(patternTypeResolver.relationColumnsOrNull(nodeClass)).containsExactly(node);
    }

    @Test
    void aFeatureOfAClassIsARelationOfItsHolderAndItsValue() {
        var weight = parsedPackage.classByName("Node").featureByName("weight").eObject();

        assertThat(patternTypeResolver.relationColumnsOrNull(weight)).containsExactly(node, integer);
    }

    @Test
    void aGlobalFeatureIsARelationOfItsValueAlone() {
        var limit = parsedPackage.globalFeatureByName("limit").eObject();

        assertThat(patternTypeResolver.relationColumnsOrNull(limit)).containsExactly(integer);
    }

    @Test
    void aPatternOfAPackageIsARelationOfItsParameters() {
        var heavier = patternNamed("heavier");

        assertThat(patternTypeResolver.relationColumnsOrNull(heavier)).containsExactly(node, integer);
    }

    @Test
    void anErrorPredicateOfAClassIsNoRelation() {
        var above = parsedPackage.classByName("Holder").eObject().getMembers().get(2);

        assertThat(patternTypeResolver.relationColumnsOrNull(above)).isNull();
    }

    @Test
    void aBoolAndAnAnyFeatureReadAsTruthWithTheirHolderOnly() {
        var nodeClass = parsedPackage.classByName("Node");
        var active = nodeClass.featureByName("active").eObject();
        var anything = nodeClass.featureByName("anything").eObject();

        assertThat(patternTypeResolver.readsAsTruth(active, 1)).isTrue();
        assertThat(patternTypeResolver.readsAsTruth(anything, 1)).isTrue();
        assertThat(patternTypeResolver.readsAsTruth(active, 2)).isFalse();
        assertThat(patternTypeResolver.readsAsTruth(anything, 2)).isFalse();
    }

    @Test
    void anErrorPredicateOfAClassTakesSelfBeforeItsParameters() {
        var above = (PatternDeclaration)
                parsedPackage.classByName("Holder").eObject().getMembers().get(2);

        assertThat(patternTypeResolver.parametersOf(above))
                .containsExactly(
                        new Parameter(above.getSelfVariable(), holder),
                        new Parameter(above.getParameters().getFirst(), integer));
    }

    @Test
    void aDerivedFeatureTakesSelfAndItself() {
        var heavy = parsedPackage.classByName("Holder").featureByName("heavy").eObject();

        assertThat(patternTypeResolver.parametersOf(heavy))
                .containsExactly(new Parameter(heavy.getSelfVariable(), holder), new Parameter(heavy, node));
    }

    @Test
    void aDataFeatureHoldingSeveralValuesIsNeitherARelationNorAValue() {
        var weights = parsedPackage.classByName("Node").featureByName("weights").eObject();

        assertThat(patternTypeResolver.relationColumnsOrNull(weights)).isNull();
        assertThat(patternTypeResolver.readsAsValue(weights)).isFalse();
    }

    @Test
    void aFeatureOfAFeaturesBlockIsARelationOfTheInstancesOfThatFeatureAndItsValue() {
        var nodeFeature = parsedPackage.classByName("Holder").featureByName("node");
        var extra = nodeFeature.innerFeatures().getFirst().eObject();

        assertThat(patternTypeResolver.relationColumnsOrNull(extra))
                .containsExactly(new PatternType(Kind.NODE, nodeFeature.eObject()), integer);
        assertThat(patternTypeResolver.readsAsValue(extra)).isTrue();
    }

    private PatternDeclaration patternNamed(String name) {
        return parsedPackage.getOxstsPackage().getDeclarations().stream()
                .filter(PatternDeclaration.class::isInstance)
                .map(PatternDeclaration.class::cast)
                .filter(declaration -> {
                    return declaration.getName().equals(name);
                })
                .findFirst()
                .orElseThrow();
    }
}
