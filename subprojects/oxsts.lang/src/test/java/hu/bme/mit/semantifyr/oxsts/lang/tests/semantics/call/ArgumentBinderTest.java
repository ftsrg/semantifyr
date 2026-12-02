/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.oxsts.lang.tests.semantics.call;

import static org.assertj.core.api.Assertions.assertThat;

import com.google.inject.Inject;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.call.ArgumentBinder;
import hu.bme.mit.semantifyr.oxsts.lang.semantics.call.ArgumentBinding;
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts;
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.Argument;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.CallSuffixExpression;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.NamedElement;
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ParameterDeclaration;
import java.util.List;
import org.eclipse.emf.ecore.EObject;
import org.eclipse.xtext.EcoreUtil2;
import org.eclipse.xtext.nodemodel.util.NodeModelUtils;
import org.junit.jupiter.api.Test;

@InjectWithOxsts
public class ArgumentBinderTest {

    private static final String COUNTER = """
            package test
            class Counter {
                var count: int := 0
                tran add(first: int, second: int[0..1], third: int[0..1]) {
                    count := count + first
                }
                tran pair(left: int, right: int) {
                    count := left + right
                }
                redefine tran {
                    inline %s
                }
            }
            """;

    private static final String ANNOTATED = """
            package test
            annotation Pair(first: int, second: int[0..1])
            @Pair(%s)
            class Annotated {
            }
            """;

    @Inject
    private OxstsPackageParseHelper parseHelper;

    @Inject
    private ArgumentBinder argumentBinder;

    @Test
    void positionalArgumentsBindTheParametersAtTheirPositions() {
        var binding = bindCall("add(1, 2)");

        assertThat(texts(binding.boundArguments())).containsExactly("1", "2", null);
        assertThat(binding.unboundRequired()).isEmpty();
        assertThat(binding.excessArguments()).isFalse();
    }

    @Test
    void omittedOptionalParametersAreNotUnbound() {
        var binding = bindCall("add(1)");

        assertThat(texts(binding.boundArguments())).containsExactly("1", null, null);
        assertThat(binding.unboundRequired()).isEmpty();
    }

    @Test
    void anOmittedRequiredParameterBeforeOptionalOnesIsUnbound() {
        var binding = bindCall("add()");

        assertThat(names(binding.unboundRequired())).containsExactly("first");
    }

    @Test
    void onlyTheOmittedRequiredParametersAreUnbound() {
        assertThat(names(bindCall("pair(1)").unboundRequired())).containsExactly("right");
        assertThat(names(bindCall("pair()").unboundRequired())).containsExactly("left", "right");
    }

    @Test
    void anArgumentBeyondTheParametersIsExcess() {
        assertThat(bindCall("pair(1, 2, 3)").excessArguments()).isTrue();
        assertThat(bindCall("pair(1, 2)").excessArguments()).isFalse();
    }

    @Test
    void namedArgumentsAfterPositionalOnesBindTheParametersOfTheirNames() {
        var binding = bindCall("add(1, third = 3, second = 2)");

        assertThat(texts(binding.boundArguments())).containsExactly("1", "second = 2", "third = 3");
        assertThat(binding.positionalAfterNamed()).isEmpty();
        assertThat(binding.boundTwice()).isEmpty();
    }

    @Test
    void aRequiredParameterBesideNamedOptionalOnesIsUnbound() {
        var binding = bindCall("add(second = 2)");

        assertThat(names(binding.unboundRequired())).containsExactly("first");
    }

    @Test
    void aParameterBoundByPositionAndByNameIsBoundTwiceAtTheNamedArgument() {
        var binding = bindCall("add(1, first = 2)");

        assertThat(texts(binding.boundTwice())).containsExactly("first = 2");
    }

    @Test
    void aPositionalArgumentBetweenNamedOnesBindsNothing() {
        var binding = bindCall("add(first = 1, 2, second = 2)");

        assertThat(texts(binding.positionalAfterNamed())).containsExactly("2");
        assertThat(text(binding.firstNamed())).isEqualTo("first = 1");
        assertThat(texts(binding.boundArguments())).containsExactly("first = 1", "second = 2", null);
    }

    @Test
    void aPositionalArgumentAfterANamedOneBindsNoParameterAtItsPosition() {
        var binding = bindCall("add(third = 3, 2)");

        assertThat(texts(binding.boundArguments())).containsExactly(null, null, "third = 3");
        assertThat(texts(binding.positionalAfterNamed())).containsExactly("2");
    }

    @Test
    void positionalArgumentsAfterANamedOneAreNoExcess() {
        var binding = bindCall("add(third = 3, 1, 2, 4)");

        assertThat(binding.excessArguments()).isFalse();
        assertThat(texts(binding.positionalAfterNamed())).containsExactly("1", "2", "4");
    }

    @Test
    void annotationArgumentsBindTheParametersOfTheirNames() {
        assertThat(texts(bindAnnotation("second = 1, first = 2").boundArguments()))
                .containsExactly("first = 2", "second = 1");
        assertThat(texts(bindAnnotation("second = 2").boundArguments())).containsExactly(null, "second = 2");
    }

    @Test
    void anAnnotationParameterNamedTwiceIsBoundTwiceAtTheSecondArgument() {
        var binding = bindAnnotation("second = 1, second = 2");

        assertThat(texts(binding.boundTwice())).containsExactly("second = 2");
    }

    @Test
    void aParameterIsOptionalExactlyWhenItsLowerBoundIsZero() {
        var parsedPackage = parseHelper.parse("""
            package test
            class Counter {
                var count: int := 0
                tran mixed(first: int, firstOptional: int[0..1], second: int[1], many: int[0..*]) {
                    count := first
                }
            }
            """);
        parsedPackage.assertNoResourceErrors();
        var parameters = parsedPackage
                .classByName("Counter")
                .namedTransition("mixed")
                .eObject()
                .getParameters();

        assertThat(parameters).extracting(argumentBinder::isOptional).containsExactly(false, true, false, true);
    }

    private ArgumentBinding bindCall(String call) {
        var parsedPackage = parseHelper.parse(COUNTER.formatted(call));
        parsedPackage.assertNoResourceErrors();
        var callExpression = EcoreUtil2.eAllOfType(parsedPackage.getOxstsPackage(), CallSuffixExpression.class)
                .getFirst();
        var transitionName = text(callExpression.getPrimary());
        var parameters = parsedPackage
                .classByName("Counter")
                .namedTransition(transitionName)
                .eObject()
                .getParameters();
        return argumentBinder.bind(callExpression.getArguments(), parameters);
    }

    private ArgumentBinding bindAnnotation(String arguments) {
        var parsedPackage = parseHelper.parse(ANNOTATED.formatted(arguments));
        parsedPackage.assertNoResourceErrors();
        var annotation = parsedPackage
                .classByName("Annotated")
                .eObject()
                .getAnnotation()
                .getAnnotations()
                .getFirst();
        return argumentBinder.bind(
                annotation.getArguments(), annotation.getDeclaration().getParameters());
    }

    private static List<String> texts(List<Argument> arguments) {
        return arguments.stream().map(ArgumentBinderTest::text).toList();
    }

    private static String text(EObject element) {
        if (element == null) {
            return null;
        }
        return NodeModelUtils.getTokenText(NodeModelUtils.findActualNodeFor(element));
    }

    private static List<String> names(List<ParameterDeclaration> parameters) {
        return parameters.stream().map(NamedElement::getName).toList();
    }
}
