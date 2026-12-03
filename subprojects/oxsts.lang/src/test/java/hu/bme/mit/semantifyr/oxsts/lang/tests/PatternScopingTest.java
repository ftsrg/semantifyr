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
import hu.bme.mit.semantifyr.oxsts.lang.validation.OxstsValidator;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternAtom;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration;
import java.util.List;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.emf.ecore.resource.ResourceSet;
import org.eclipse.emf.ecore.util.EcoreUtil;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.resource.XtextResourceSet;
import org.eclipse.xtext.testing.util.ParseHelper;
import org.eclipse.xtext.util.CancelIndicator;
import org.eclipse.xtext.validation.CheckMode;
import org.eclipse.xtext.validation.IResourceValidator;
import org.junit.jupiter.api.Test;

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

    @Test
    void featureOfAnImportedClassResolvesByItsQualifiedName() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var statecharts = parse(resourceSet, STATECHARTS);
        var model = validate(parse(resourceSet, """
            package example::model

            import example::statecharts

            pred member(chart: Statechart, state: State) {
                Statechart::states(chart, state)
            }
            """));

        model.assertNoResourceErrors();
        model.assertNoValidationIssues();
        assertThat(symbolsOf(model, "member")).containsExactly(featureOf(statecharts, "Statechart", "states"));
    }

    @Test
    void featureResolvesByItsSimpleNameWhereNoOtherFeatureHasIt() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var statecharts = parse(resourceSet, STATECHARTS);
        var model = validate(parse(resourceSet, """
            package example::model

            import example::statecharts

            pred initialState(chart: Statechart, state: State) {
                initial(chart, state)
            }
            """));

        model.assertNoResourceErrors();
        model.assertNoValidationIssues();
        assertThat(symbolsOf(model, "initialState")).containsExactly(featureOf(statecharts, "Statechart", "initial"));
    }

    @Test
    void inheritedFeatureResolvesThroughTheSubclass() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var statecharts = parse(resourceSet, STATECHARTS);
        var model = validate(parse(resourceSet, """
            package example::model

            import example::statecharts

            pred lightState(light: TrafficLight, state: State) {
                TrafficLight::states(light, state)
            }
            """));

        model.assertNoResourceErrors();
        model.assertNoValidationIssues();
        assertThat(symbolsOf(model, "lightState")).containsExactly(featureOf(statecharts, "Statechart", "states"));
    }

    @Test
    void patternOfAnImportedPackageResolves() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var statecharts = parse(resourceSet, STATECHARTS);
        var model = validate(parse(resourceSet, """
            package example::model

            import example::statecharts

            pred cycle(state: State) {
                reaches(state, state)
            }
            """));

        model.assertNoResourceErrors();
        model.assertNoValidationIssues();
        assertThat(symbolsOf(model, "cycle")).containsExactly(patternOf(statecharts, "reaches"));
    }

    @Test
    void classWinsOverAFeatureOfItsName() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var model = validate(parse(resourceSet, """
            package example::model

            class Mode

            class Machine {
                refers Mode: Machine[0..1]
            }

            pred mode(mode: Mode) {
                Mode(mode)
            }

            pred linked(machine: Machine, other: Machine) {
                Machine::Mode(machine, other)
            }
            """));

        model.assertNoResourceErrors();
        model.assertNoValidationIssues();
        assertThat(symbolsOf(model, "mode"))
                .containsExactly(model.classByName("Mode").eObject());
        assertThat(symbolsOf(model, "linked"))
                .containsExactly(
                        model.classByName("Machine").featureByName("Mode").eObject());
    }

    @Test
    void parameterDoesNotShadowAFeatureOfItsName() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var statecharts = parse(resourceSet, STATECHARTS);
        var model = validate(parse(resourceSet, """
            package example::model

            import example::statecharts

            pred hasStates(states: Statechart) {
                states(states, _)
            }
            """));

        model.assertNoResourceErrors();
        model.assertNoValidationIssues();
        assertThat(symbolsOf(model, "hasStates")).containsExactly(featureOf(statecharts, "Statechart", "states"));
    }

    @Test
    void simpleNameOfFeaturesOfTwoClassesIsAmbiguous() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var model = validate(parse(resourceSet, """
            package example::model

            class Task {
                refers next: Task[0..1]
            }

            class Queue {
                refers next: Queue[0..1]
            }

            pred following(task: Task, other: Task) {
                next(task, other)
            }
            """));

        model.assertNoResourceErrors();
        model.assertHasValidationIssue(OxstsValidator.AMBIGUOUS_REFERENCE, "Task::next");
        model.assertHasValidationIssue(OxstsValidator.AMBIGUOUS_REFERENCE, "Queue::next");
    }

    @Test
    void aClassMemberResolvesItsOwnFeatureWhoseNameIsAmbiguousOutsideTheClass() throws Exception {
        var resourceSet = resourceSetProvider.get();
        var model = validate(parse(resourceSet, """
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
            """));

        model.assertNoResourceErrors();
        model.assertNoValidationIssues();
        var invariant = (PatternDeclaration)
                model.classByName("Task").eObject().getMembers().get(1);
        assertThat(EcoreUtil2.getAllContentsOfType(invariant, PatternAtom.class)
                        .getFirst()
                        .getSymbol())
                .isEqualTo(featureOf(model, "Task", "next"));
    }

    private List<EObject> symbolsOf(WrappedOxstsPackage parsedPackage, String patternName) {
        var pattern = parsedPackage.getOxstsPackage().getDeclarations().stream()
                .filter(PatternDeclaration.class::isInstance)
                .map(PatternDeclaration.class::cast)
                .filter(declaration -> {
                    return declaration.getName().equals(patternName);
                })
                .findFirst()
                .orElseThrow();
        return EcoreUtil2.getAllContentsOfType(pattern, PatternAtom.class).stream()
                .<EObject>map(PatternAtom::getSymbol)
                .toList();
    }

    private EObject featureOf(WrappedOxstsPackage parsedPackage, String className, String featureName) {
        return parsedPackage.classByName(className).featureByName(featureName).eObject();
    }

    private EObject patternOf(WrappedOxstsPackage parsedPackage, String patternName) {
        return parsedPackage.getOxstsPackage().getDeclarations().stream()
                .filter(declaration -> {
                    return declaration instanceof PatternDeclaration
                            && declaration.getName().equals(patternName);
                })
                .findFirst()
                .orElseThrow();
    }

    private WrappedOxstsPackage parse(ResourceSet resourceSet, String text) throws Exception {
        return new WrappedOxstsPackage(parseHelper.parse(text, resourceSet), null);
    }

    private WrappedOxstsPackage validate(WrappedOxstsPackage parsedPackage) {
        var resource = parsedPackage.getOxstsPackage().eResource();
        EcoreUtil.resolveAll(resource.getResourceSet());
        var issues = resourceValidator.validate(resource, CheckMode.ALL, CancelIndicator.NullImpl);
        return new WrappedOxstsPackage(parsedPackage.getOxstsPackage(), issues);
    }
}
