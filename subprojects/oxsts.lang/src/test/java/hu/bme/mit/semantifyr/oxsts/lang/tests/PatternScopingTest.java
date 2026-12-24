/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import com.google.inject.Provider;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.WrappedOxstsPackage;
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsIssueCodes;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariable;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternVariableReference;
import java.util.ArrayList;
import java.util.List;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.diagnostics.Severity;
import org.eclipse.xtext.resource.XtextResourceSet;
import org.eclipse.xtext.scoping.IScopeProvider;
import org.eclipse.xtext.testing.util.ParseHelper;
import org.eclipse.xtext.util.CancelIndicator;
import org.eclipse.xtext.validation.CheckMode;
import org.eclipse.xtext.validation.IResourceValidator;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@InjectWithOxsts
public class PatternScopingTest {

    private static final String STATECHARTS = """
            package example::statecharts

            class State {
                refers next: State[0..*]
            }

            class Statechart {
                contains states: State[0..*]
                refers initial: State
            }

            class TrafficLight : Statechart {
                contains red: State subsets states
                redefine refers initial: State = red
            }

            pred reaches(source: State, target: State) {
                next+(source, target)
            }
            """;

    @Inject
    private ParseHelper<OxstsModelPackage> parseHelper;

    @Inject
    private Provider<XtextResourceSet> resourceSetProvider;

    @Inject
    private IResourceValidator resourceValidator;

    @Inject
    private IScopeProvider scopeProvider;

    @Test
    void featureOfAnImportedClassResolvesByItsQualifiedName() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var statecharts = parse(resourceSet, STATECHARTS);
        var model = parse(resourceSet, """
            package example::model

            import example::statecharts

            pred member(chart: Statechart, state: State) {
                Statechart::states(chart, state)
            }
            """);
        resolve(model);

        model.assertNoResourceErrors();
        assertThat(symbolsOf(model, "member")).containsExactly(featureOf(statecharts, "Statechart", "states"));
    }

    @Test
    void featureResolvesByItsSimpleNameWhereNoOtherFeatureHasIt() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var statecharts = parse(resourceSet, STATECHARTS);
        var model = parse(resourceSet, """
            package example::model

            import example::statecharts

            pred initialState(chart: Statechart, state: State) {
                initial(chart, state)
            }
            """);
        resolve(model);

        model.assertNoResourceErrors();
        assertThat(symbolsOf(model, "initialState")).containsExactly(featureOf(statecharts, "Statechart", "initial"));
    }

    @Test
    void inheritedFeatureResolvesThroughTheSubclass() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var statecharts = parse(resourceSet, STATECHARTS);
        var model = parse(resourceSet, """
            package example::model

            import example::statecharts

            pred lightState(light: TrafficLight, state: State) {
                TrafficLight::states(light, state)
            }
            """);
        resolve(model);

        model.assertNoResourceErrors();
        assertThat(symbolsOf(model, "lightState")).containsExactly(featureOf(statecharts, "Statechart", "states"));
    }

    @Test
    void patternOfAnImportedPackageResolves() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var statecharts = parse(resourceSet, STATECHARTS);
        var model = parse(resourceSet, """
            package example::model

            import example::statecharts

            pred cycle(state: State) {
                reaches(state, state)
            }
            """);
        resolve(model);

        model.assertNoResourceErrors();
        assertThat(symbolsOf(model, "cycle")).containsExactly(statecharts.patternByName("reaches"));
    }

    @Test
    void parameterDoesNotShadowAFeatureOfItsName() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var statecharts = parse(resourceSet, STATECHARTS);
        var model = parse(resourceSet, """
            package example::model

            import example::statecharts

            pred hasStates(states: Statechart) {
                states(states, _)
            }
            """);
        resolve(model);

        model.assertNoResourceErrors();
        assertThat(symbolsOf(model, "hasStates")).containsExactly(featureOf(statecharts, "Statechart", "states"));
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                """
            class next
            """,
                """
            pred next(task: Task, other: Task) {
                Task::next(task, other)
            }
            """,
                """
            global containment next: Task
            """,
                """
            class Queue {
                refers next: Queue[0..1]
            }
            """,
            })
    void simpleNameOfAFeatureIsAmbiguousWhenAnythingElseHasItAndTheClassNameResolvesIt(String sameName)
            throws Exception {
        var resourceSet = resourceSetProvider.get();
        var model = parse(resourceSet, """
            package example::model

            class Task {
                refers next: Task[0..1]
            }

            pred following(task: Task, other: Task) {
                next(task, other)
            }

            pred qualified(task: Task, other: Task) {
                Task::next(task, other)
            }

            """ + sameName);
        var validatedModel = validate(model);

        validatedModel.assertNoResourceErrors();
        assertThat(validatedModel.getIssues())
                .filteredOn(issue -> {
                    return issue.getSeverity() == Severity.ERROR;
                })
                .extracting(issue -> {
                    return issue.getCode() + "@" + issue.getLineNumber();
                })
                .containsExactly(OxstsIssueCodes.AMBIGUOUS_REFERENCE + "@8");
        assertThat(symbolsOf(validatedModel, "qualified")).containsExactly(featureOf(validatedModel, "Task", "next"));
    }

    @Test
    void aClassMemberResolvesItsOwnFeatureWhoseNameIsAmbiguousOutsideTheClass() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var model = parse(resourceSet, """
            package example::model

            class Task {
                refers next: Task[0..1]

                error pred last() {
                    !next(self, _)
                }
            }

            class Queue {
                refers next: Queue[0..1]
            }
            """);
        var validatedModel = validate(model);

        validatedModel.assertNoResourceErrors();
        validatedModel.assertNoValidationIssues();
        var invariant = (PatternDeclaration)
                validatedModel.classByName("Task").eObject().getMembers().get(1);
        assertThat(EcoreUtil2.getAllContentsOfType(invariant, PatternAtom.class)
                        .getFirst()
                        .getSymbol())
                .isEqualTo(featureOf(validatedModel, "Task", "next"));
    }

    @Test
    void aClassMemberResolvesAnInheritedFeatureBeforeAPatternOfItsName() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var model = parse(resourceSet, """
            package example::model

            class State

            class Transition {
                refers from: State
                refers to: State
            }

            class Special : Transition {
                error pred loop() {
                    from(self, state)
                    to(self, state)
                }
            }

            pred from(transition: Transition, state: State) {
                Transition::from(transition, state)
            }
            """);
        var validatedModel = validate(model);

        validatedModel.assertNoResourceErrors();
        validatedModel.assertNoValidationIssues();
        var invariant = (PatternDeclaration)
                validatedModel.classByName("Special").eObject().getMembers().getFirst();
        assertThat(EcoreUtil2.getAllContentsOfType(invariant, PatternAtom.class)
                        .getFirst()
                        .getSymbol())
                .isEqualTo(featureOf(validatedModel, "Transition", "from"));
    }

    @Test
    void featureDeclaredInTheBlockOfAFeatureResolvesByItsSimpleName() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var model = parse(resourceSet, """
            package example::model

            class Bulb

            class Light

            class Lamp {
                contains light: Light {
                    contains bulb: Bulb
                }
            }

            pred fitted(light: Light, fitting: Bulb) {
                bulb(light, fitting)
            }
            """);
        var validatedModel = validate(model);

        validatedModel.assertNoResourceErrors();
        validatedModel.assertNoValidationIssues();
        assertThat(symbolsOf(validatedModel, "fitted"))
                .containsExactly(validatedModel
                        .classByName("Lamp")
                        .featureByName("light")
                        .innerFeatures()
                        .getFirst()
                        .eObject());
    }

    @Test
    void featureDeclaredInTheBlockOfAFeatureResolvesByItsQualifiedNameThroughThatFeature() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var model = parse(resourceSet, """
            package example::model

            class Bulb

            class Light

            class Lamp {
                contains light: Light {
                    contains bulb: Bulb
                }
            }

            pred fitted(light: Light, fitting: Bulb) {
                Lamp::light::bulb(light, fitting)
            }
            """);
        var validatedModel = validate(model);

        validatedModel.assertNoResourceErrors();
        validatedModel.assertNoValidationIssues();
        assertThat(symbolsOf(validatedModel, "fitted"))
                .containsExactly(validatedModel
                        .classByName("Lamp")
                        .featureByName("light")
                        .innerFeatures()
                        .getFirst()
                        .eObject());
    }

    @Test
    void theAmbiguityOfASimpleNameProposesNamesThatResolve() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var model = parse(resourceSet, """
            package example::model

            class Bulb

            class Light

            class Lamp {
                contains light: Light {
                    contains bulb: Bulb
                }
            }

            global containment bulb: Bulb

            pred fitted(light: Light, fitting: Bulb) {
                bulb(light, fitting)
            }

            pred proposed(light: Light, fitting: Bulb) {
                example::model::bulb(fitting)
                Lamp::light::bulb(light, fitting)
            }
            """);
        var validatedModel = validate(model);

        validatedModel.assertNoResourceErrors();
        assertThat(validatedModel.getIssues())
                .extracting(issue -> {
                    return issue.getSeverity() + " " + issue.getCode() + "@" + issue.getLineNumber() + " "
                            + issue.getMessage();
                })
                .containsExactly(
                        Severity.ERROR + " " + OxstsIssueCodes.AMBIGUOUS_REFERENCE
                                + "@16 Ambiguous reference 'bulb': it names example::model::bulb and Lamp::light::bulb; write the qualified name.");
        assertThat(symbolsOf(validatedModel, "proposed"))
                .containsExactly(
                        validatedModel.globalFeatureByName("bulb").eObject(),
                        validatedModel
                                .classByName("Lamp")
                                .featureByName("light")
                                .innerFeatures()
                                .getFirst()
                                .eObject());
    }

    @Test
    void theSymbolsOfABlockListAnInnerFeatureByItsQualifiedNameAndNotTheSimpleNameItSharesWithAPattern()
            throws Exception {
        var resourceSet = resourceSetProvider.get();
        var model = parse(resourceSet, """
            package example::model

            class Bulb

            class Light

            class Lamp {
                contains light: Light {
                    contains bulb: Bulb
                }
            }

            pred bulb(fitting: Bulb) {
                Bulb(fitting)
            }

            pred fitted(light: Light, fitting: Bulb) {
                Lamp::light::bulb(light, fitting)
            }
            """);
        var atom = EcoreUtil2.getAllContentsOfType(resolve(model).patternByName("fitted"), PatternAtom.class)
                .getFirst();

        var names = new ArrayList<String>();
        for (var description : scopeProvider
                .getScope(atom, OxstsPackage.Literals.PATTERN_ATOM__SYMBOL)
                .getAllElements()) {
            names.add(description.getName().toString("::"));
        }

        assertThat(names).contains("Lamp::light::bulb").doesNotContain("bulb");
    }

    @Test
    void theSymbolsOfABlockListAClassMemberUnderTheFullyQualifiedNameOfItsClass() throws Exception {
        var model = parse(resourceSetProvider.get(), """
            package example::model

            class Node {
                refers next: Node[0..*]
            }

            pred linked(source: Node, target: Node) {
                example::model::Node::next(source, target)
            }
            """);
        var atom = EcoreUtil2.getAllContentsOfType(resolve(model).patternByName("linked"), PatternAtom.class)
                .getFirst();

        var names = new ArrayList<String>();
        for (var description : scopeProvider
                .getScope(atom, OxstsPackage.Literals.PATTERN_ATOM__SYMBOL)
                .getAllElements()) {
            names.add(description.getName().toString("::"));
        }

        assertThat(names).contains("example::model::Node::next");
    }

    @Test
    void aUseOfAParameterLinksToTheParameterAndTwoUsesOfANameLinkToOneVariableOfTheBlock() throws Exception {
        var model = parse(resourceSetProvider.get(), STATECHARTS + """

            pred twoSteps(source: State, target: State) {
                next(source, middle)
                next(middle, target)
            }
            """);
        resolve(model);

        model.assertNoResourceErrors();
        var pattern = model.patternByName("twoSteps");
        var uses = usesOf(pattern);
        assertThat(uses.get(0)).isSameAs(pattern.getParameters().get(0));
        assertThat(uses.get(3)).isSameAs(pattern.getParameters().get(1));
        assertThat(uses.get(1)).isSameAs(uses.get(2)).isInstanceOf(PatternVariable.class);
        assertThat(uses.get(1).eContainer()).isSameAs(pattern.getBodies().getFirst());
    }

    @Test
    void aNestedQuantifierTakesTheVariablesOfItsBlockAndHasItsOwnForNewNames() throws Exception {
        var model = parse(resourceSetProvider.get(), STATECHARTS + """

            pred stuck(source: State) {
                next(source, middle)
                !next(middle, other)
                !next(source, other)
            }
            """);
        resolve(model);

        model.assertNoResourceErrors();
        var stuck = model.patternByName("stuck");
        var literals = stuck.getBodies().getFirst().getLiterals();
        var uses = usesOf(stuck);
        assertThat(uses.get(2)).isSameAs(uses.get(1));
        assertThat(uses.get(3).eContainer()).isSameAs(literals.get(1));
        assertThat(uses.get(5).eContainer()).isSameAs(literals.get(2));
        assertThat(uses.get(5)).isNotSameAs(uses.get(3));
    }

    @Test
    void everyUnderscoreIsAVariableOfItsOwn() throws Exception {
        var model = parse(resourceSetProvider.get(), STATECHARTS + """

            pred linked() {
                next(_, _)
            }
            """);
        resolve(model);

        model.assertNoResourceErrors();
        var uses = usesOf(model.patternByName("linked"));
        assertThat(uses.get(0)).isNotSameAs(uses.get(1));
        assertThat(uses).extracting(NamedElement::getName).containsExactly("_", "_");
    }

    @Test
    void selfAndTheNameOfADerivedFeatureLinkToTheHolderAndTheFeature() throws Exception {
        var model = parse(resourceSetProvider.get(), STATECHARTS + """

            class Loop : State {
                derived refers successors: State[0..*] {
                    next(self, successors)
                }
            }
            """);
        resolve(model);

        model.assertNoResourceErrors();
        var successors = model.classByName("Loop").featureByName("successors").eObject();
        assertThat(usesOf(successors)).containsExactly(successors.getSelfVariable(), successors);
    }

    @Test
    void aVariableNamedAsAGlobalFeatureIsAVariable() throws Exception {
        var model = parse(resourceSetProvider.get(), STATECHARTS + """

            global containment anchor: State

            pred anchored(source: State) {
                next(source, anchor)
            }
            """);
        resolve(model);

        model.assertNoResourceErrors();
        assertThat(usesOf(model.patternByName("anchored")).get(1)).isInstanceOf(PatternVariable.class);
    }

    private static List<NamedElement> usesOf(EObject definition) {
        return EcoreUtil2.getAllContentsOfType(definition, PatternVariableReference.class).stream()
                .map(PatternVariableReference::getVariable)
                .toList();
    }

    private List<EObject> symbolsOf(WrappedOxstsPackage parsedPackage, String patternName) {
        return EcoreUtil2.getAllContentsOfType(parsedPackage.patternByName(patternName), PatternAtom.class).stream()
                .<EObject>map(PatternAtom::getSymbol)
                .toList();
    }

    private EObject featureOf(WrappedOxstsPackage parsedPackage, String className, String featureName) {
        return parsedPackage.classByName(className).featureByName(featureName).eObject();
    }

    private WrappedOxstsPackage parse(ResourceSet resourceSet, String text) throws Exception {
        return new WrappedOxstsPackage(parseHelper.parse(text, resourceSet), null);
    }

    private WrappedOxstsPackage resolve(WrappedOxstsPackage parsedPackage) {
        EcoreUtil.resolveAll(parsedPackage.getOxstsPackage().eResource().getResourceSet());
        return parsedPackage;
    }

    private WrappedOxstsPackage validate(WrappedOxstsPackage parsedPackage) {
        var resource = resolve(parsedPackage).getOxstsPackage().eResource();
        var issues = resourceValidator.validate(resource, CheckMode.ALL, CancelIndicator.NullImpl);
        return new WrappedOxstsPackage(parsedPackage.getOxstsPackage(), issues);
    }
}
