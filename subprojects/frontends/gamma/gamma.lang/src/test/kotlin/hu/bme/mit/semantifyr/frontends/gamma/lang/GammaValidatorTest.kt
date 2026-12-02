/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma.lang

import com.google.inject.Inject
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaPackage
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaRoot
import hu.bme.mit.semantifyr.frontends.gamma.lang.tests.InjectWithGamma
import hu.bme.mit.semantifyr.frontends.gamma.lang.validation.GammaValidator
import org.eclipse.emf.common.util.URI
import org.eclipse.xtext.resource.XtextResourceSet
import org.eclipse.xtext.testing.util.ParseHelper
import org.eclipse.xtext.testing.validation.ValidationTestHelper
import org.junit.jupiter.api.Test

@InjectWithGamma
class GammaValidatorTest {

    @Inject
    private lateinit var parseHelper: ParseHelper<GammaRoot>

    @Inject
    private lateinit var validationTestHelper: ValidationTestHelper

    private fun statechart(body: String, annotation: String = ""): GammaRoot {
        return parseHelper.parse(
            """
                package test
                interface Control {
                    in event start
                }
                $annotation
                statechart Machine [
                    port control : provides Control
                ] {
                    timeout delay
                    region Main {
                        initial Start
                        state Idle
                        state Busy
                    }
                    transition from Start to Idle
                    $body
                }
            """.trimIndent(),
        )
    }

    @Test
    fun `a transition leaving a state needs a trigger`() {
        val model = statechart("transition from Idle to Busy")

        validationTestHelper.assertError(model, GammaPackage.Literals.TRANSITION, GammaValidator.TRIGGERLESS_TRANSITION)
    }

    @Test
    fun `a timeout is set to one value`() {
        val model = statechart(
            """
                transition from Idle to Busy when control.start / set delay := 1 s;
                transition from Busy to Idle when control.start / set delay := 2 s;
            """,
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.SET_TIMEOUT_ACTION, GammaValidator.TIMEOUT_SET_TO_DIFFERENT_VALUES)
    }

    @Test
    fun `a time value is positive`() {
        val model = statechart("transition from Idle to Busy when control.start / set delay := 0 s;")

        validationTestHelper.assertError(model, GammaPackage.Literals.SET_TIMEOUT_ACTION, GammaValidator.NON_POSITIVE_TIME)
    }

    @Test
    fun `state names are unique within a statechart`() {
        val model = parseHelper.parse(
            """
                package test
                statechart Machine {
                    region Main {
                        initial Start
                        state Idle {
                            region Inner {
                                initial InnerStart
                                state Idle
                            }
                        }
                    }
                    transition from Start to Idle
                }
            """.trimIndent(),
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.STATE, GammaValidator.DUPLICATE_STATE_NAME)
    }

    @Test
    fun `transitions sharing source, target and trigger ask for an id`() {
        val unnamed = statechart(
            """
                transition from Idle to Busy when control.start
                transition from Idle to Busy when control.start
            """,
        )
        val named = statechart(
            """
                @(First)
                transition from Idle to Busy when control.start
                @(Second)
                transition from Idle to Busy when control.start
            """,
        )

        validationTestHelper.assertWarning(unnamed, GammaPackage.Literals.TRANSITION, GammaValidator.INDISTINGUISHABLE_TRANSITIONS)
        validationTestHelper.assertNoIssue(named, GammaPackage.Literals.TRANSITION, GammaValidator.INDISTINGUISHABLE_TRANSITIONS)
    }

    @Test
    fun `transition ids are unique within a statechart`() {
        val model = statechart(
            """
                @(First)
                transition from Idle to Busy when control.start
                @(First)
                transition from Busy to Idle when control.start
            """,
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.TRANSITION, GammaValidator.DUPLICATE_TRANSITION_ID)
    }

    @Test
    fun `a non-zero priority has an effect only under value-based priority`() {
        val off = statechart("transition (2) from Idle to Busy when control.start")
        val orderBased = statechart("transition (2) from Idle to Busy when control.start", annotation = "@TransitionPriority = order-based")
        val zero = statechart("transition (0) from Idle to Busy when control.start")
        val valueBased = statechart("transition (2) from Idle to Busy when control.start", annotation = "@TransitionPriority = value-based")

        validationTestHelper.assertWarning(off, GammaPackage.Literals.TRANSITION, GammaValidator.INEFFECTIVE_PRIORITY)
        validationTestHelper.assertWarning(orderBased, GammaPackage.Literals.TRANSITION, GammaValidator.INEFFECTIVE_PRIORITY)
        validationTestHelper.assertNoIssue(zero, GammaPackage.Literals.TRANSITION, GammaValidator.INEFFECTIVE_PRIORITY)
        validationTestHelper.assertNoIssue(valueBased, GammaPackage.Literals.TRANSITION, GammaValidator.INEFFECTIVE_PRIORITY)
    }

    @Test
    fun `a trace file holds a trace`() {
        val model = parseHelper.parse("package test", URI.createURI("test.get"), XtextResourceSet())

        validationTestHelper.assertError(model, GammaPackage.Literals.GAMMA_MODEL_PACKAGE, GammaValidator.INVALID_FILE_CONTENT)
    }

    private fun adapter(
        queues: String,
        composite: String = "",
        clockRate: String = "1 s",
    ): GammaRoot {
        return parseHelper.parse(
            """
                package test
                interface Signals {
                    in event first
                    out event second
                }
                statechart Receiver [
                    port signals : provides Signals
                ] {
                }
                adapter Buffered of component receiver : Receiver {
                    clock ticker (rate = $clockRate)
                    when any / run
                    $queues
                }
                $composite
            """.trimIndent(),
        )
    }

    @Test
    fun `a message is stored in one queue of an adapter`() {
        val model = adapter(
            """
                queue one (priority = 2, capacity = 1) {
                    signals.any
                }
                queue other (priority = 1, capacity = 1) {
                    signals.first
                }
            """,
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.MESSAGE_QUEUE, GammaValidator.MESSAGE_IN_SEVERAL_QUEUES)
    }

    @Test
    fun `a clock's rate is positive`() {
        val model = adapter(
            """
                queue messages (priority = 1, capacity = 1) {
                    ticker
                }
            """,
            clockRate = "0 s",
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.CLOCK_DECLARATION, GammaValidator.NON_POSITIVE_TIME)
    }

    @Test
    fun `a queue stores input events only`() {
        val model = adapter(
            """
                queue messages (priority = 1, capacity = 1) {
                    signals.second
                }
            """,
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.PORT_EVENT_REFERENCE, GammaValidator.QUEUED_OUTPUT_EVENT)
    }

    @Test
    fun `queues of equal priority are served in declaration order with a warning`() {
        val model = adapter(
            """
                queue one (priority = 1, capacity = 1) {
                    signals.first
                }
                queue other (priority = 1, capacity = 1) {
                    ticker
                }
            """,
        )

        validationTestHelper.assertWarning(model, GammaPackage.Literals.MESSAGE_QUEUE, GammaValidator.EQUAL_QUEUE_PRIORITIES)
    }

    @Test
    fun `an asynchronous composite holds asynchronous components and a synchronous one does not`() {
        val model = adapter(
            """
                queue messages (priority = 1, capacity = 1) {
                    signals.first
                }
            """,
            """
                async Wrong {
                    component receiver : Receiver
                }
                sync AlsoWrong {
                    component buffered : Buffered
                }
            """,
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.COMPONENT_INSTANCE, GammaValidator.INVALID_COMPONENT_KIND, "'Receiver' is not an asynchronous component")
        validationTestHelper.assertError(model, GammaPackage.Literals.COMPONENT_INSTANCE, GammaValidator.INVALID_COMPONENT_KIND, "'Buffered' is an asynchronous component")
    }

    private fun channelledComposite(
        keyword: String,
        events: String,
        body: String,
    ): GammaRoot {
        return parseHelper.parse(
            """
                package test
                interface Signals {
                    $events
                }
                statechart Sender [
                    port signals : requires Signals
                ] {
                }
                statechart Receiver [
                    port signals : provides Signals
                ] {
                }
                $keyword Wired [
                    port outer : requires Signals
                ] {
                    component sender : Sender
                    component receiver : Receiver
                    $body
                }
            """.trimIndent(),
        )
    }

    private val inAndOut = """
        in event first
        out event second
    """

    @Test
    fun `a provided port with an input event is on a channel or in a binding, never both`() {
        val model = channelledComposite(
            "sync",
            inAndOut,
            """
                channel [receiver.signals] -o)- [sender.signals]
                bind outer -> receiver.signals
            """,
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.CHANNEL, GammaValidator.PORT_IN_CHANNEL_AND_BINDING, "either in a channel or a port binding")
    }

    @Test
    fun `a channel connects ports of the same interface`() {
        val model = parseHelper.parse(
            """
                package test
                interface Greeting {
                    in event hello
                }
                interface Farewell {
                    in event bye
                }
                interface Conversation extends Greeting, Farewell
                statechart Host [
                    port guests : provides Conversation
                ] {
                }
                statechart Guest [
                    port host : requires Greeting
                ] {
                }
                sync Visit {
                    component host : Host
                    component guest : Guest
                    channel [host.guests] -o)- [guest.host]
                }
            """.trimIndent(),
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.CHANNEL, GammaValidator.CHANNEL_ACROSS_INTERFACES)
    }

    @Test
    fun `a channel to a port of an unresolved interface is not compared`() {
        val model = parseHelper.parse(
            """
                package test
                interface Greeting {
                    in event hello
                }
                statechart Host [
                    port guests : provides Missing
                ] {
                }
                statechart Guest [
                    port host : requires Greeting
                ] {
                }
                sync Visit {
                    component host : Host
                    component guest : Guest
                    channel [host.guests] -o)- [guest.host]
                }
            """.trimIndent(),
        )

        validationTestHelper.assertNoIssue(model, GammaPackage.Literals.CHANNEL, GammaValidator.CHANNEL_ACROSS_INTERFACES)
    }

    @Test
    fun `a transition does not lead between orthogonal regions`() {
        val model = parseHelper.parse(
            """
                package test
                interface Control {
                    in event start
                }
                statechart Machine [
                    port control : provides Control
                ] {
                    region Main {
                        initial MainInitial
                        state Outer {
                            region First {
                                initial FirstInitial
                                state Left
                            }
                            region Second {
                                initial SecondInitial
                                state Right
                            }
                        }
                    }
                    transition from MainInitial to Outer
                    transition from FirstInitial to Left
                    transition from SecondInitial to Right
                    transition from Left to Right when control.start
                }
            """.trimIndent(),
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.TRANSITION, GammaValidator.TRANSITION_BETWEEN_ORTHOGONAL_REGIONS)
        validationTestHelper.assertNoIssue(model, GammaPackage.Literals.TRANSITION, GammaValidator.INITIAL_TRANSITION_TO_ANOTHER_REGION)
    }

    @Test
    fun `an initial transition leads into its own region`() {
        val model = parseHelper.parse(
            """
                package test
                statechart Machine {
                    region Main {
                        initial MainInitial
                        state Outer {
                            region Inner {
                                state Nested
                            }
                        }
                    }
                    transition from MainInitial to Nested
                }
            """.trimIndent(),
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.TRANSITION, GammaValidator.INITIAL_TRANSITION_TO_ANOTHER_REGION)
    }

    @Test
    fun `a transition between a state and its nested state is not between orthogonal regions`() {
        val model = parseHelper.parse(
            """
                package test
                interface Control {
                    in event start
                }
                statechart Machine [
                    port control : provides Control
                ] {
                    region Main {
                        initial MainInitial
                        state Outer {
                            region Inner {
                                initial InnerInitial
                                state Nested
                            }
                        }
                    }
                    transition from MainInitial to Outer
                    transition from InnerInitial to Nested
                    transition from Outer to Nested when control.start
                }
            """.trimIndent(),
        )

        validationTestHelper.assertNoIssue(model, GammaPackage.Literals.TRANSITION, GammaValidator.TRANSITION_BETWEEN_ORTHOGONAL_REGIONS)
    }

    private fun eventPassing(
        samplesEvent: String,
        signalsEvent: String,
        passing: String,
    ): GammaRoot {
        return parseHelper.parse(
            """
                package test
                interface Samples {
                    $samplesEvent
                }
                interface Signals {
                    $signalsEvent
                }
                statechart Receiver [
                    port signals : provides Signals
                ] {
                }
                adapter Buffered of component receiver : Receiver [
                    port samples : provides Samples
                ] {
                    when any / run
                    queue messages (priority = 1, capacity = 1) {
                        $passing
                    }
                }
            """.trimIndent(),
        )
    }

    @Test
    fun `an event passing from any event of a port leads to any event of a port`() {
        val model = eventPassing("in event first", "in event first", "samples.any -> signals.first")

        validationTestHelper.assertError(model, GammaPackage.Literals.EVENT_PASSING, GammaValidator.EVENT_PASSING_TARGET_KIND)
    }

    @Test
    fun `an event passing from an event leads to an event`() {
        val model = eventPassing("in event first", "in event first", "samples.first -> signals.any")

        validationTestHelper.assertError(model, GammaPackage.Literals.EVENT_PASSING, GammaValidator.EVENT_PASSING_TARGET_KIND)
    }

    @Test
    fun `an event passing keeps the number of parameters`() {
        val model = eventPassing("in event first(value : integer)", "in event first", "samples.first -> signals.first")

        validationTestHelper.assertError(model, GammaPackage.Literals.EVENT_PASSING, GammaValidator.INCOMPATIBLE_EVENT_PASSING)
    }

    @Test
    fun `an event passing keeps the types of parameters`() {
        val model = eventPassing("in event first(value : integer)", "in event first(value : boolean)", "samples.first -> signals.first")

        validationTestHelper.assertError(model, GammaPackage.Literals.EVENT_PASSING, GammaValidator.INCOMPATIBLE_EVENT_PASSING)
    }

    @Test
    fun `an event passing keeps the declared types of record parameters`() {
        val model = parseHelper.parse(
            """
                package test
                type Reading : record {
                    value : integer
                }
                type Sample : record {
                    value : integer
                }
                interface Samples {
                    in event first(sample : Sample)
                }
                interface Signals {
                    in event first(reading : Reading)
                }
                statechart Receiver [
                    port signals : provides Signals
                ] {
                }
                adapter Buffered of component receiver : Receiver [
                    port samples : provides Samples
                ] {
                    when any / run
                    queue messages (priority = 1, capacity = 1) {
                        samples.first -> signals.first
                    }
                }
            """.trimIndent(),
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.EVENT_PASSING, GammaValidator.INCOMPATIBLE_EVENT_PASSING)
    }

    private fun typedEventPassing(
        declarations: String,
        samplesType: String,
        signalsType: String,
    ): GammaRoot {
        return parseHelper.parse(
            """
                package test
                $declarations
                interface Samples {
                    in event first(value : $samplesType)
                }
                interface Signals {
                    in event first(value : $signalsType)
                }
                statechart Receiver [
                    port signals : provides Signals
                ] {
                }
                adapter Buffered of component receiver : Receiver [
                    port samples : provides Samples
                ] {
                    when any / run
                    queue messages (priority = 1, capacity = 1) {
                        samples.first -> signals.first
                    }
                }
            """.trimIndent(),
        )
    }

    @Test
    fun `an event passing accepts an alias of a type for the type`() {
        val model = typedEventPassing("type Count : integer", "Count", "integer")

        validationTestHelper.assertNoIssue(model, GammaPackage.Literals.EVENT_PASSING, GammaValidator.INCOMPATIBLE_EVENT_PASSING)
    }

    @Test
    fun `an event passing accepts one record declaration for itself`() {
        val model = typedEventPassing("type Sample : record { value : integer }", "Sample", "Sample")

        validationTestHelper.assertNoIssue(model, GammaPackage.Literals.EVENT_PASSING, GammaValidator.INCOMPATIBLE_EVENT_PASSING)
    }

    @Test
    fun `an event passing with an unresolved parameter type reports only the link error`() {
        val model = typedEventPassing("", "Missing", "integer")

        validationTestHelper.assertNoIssue(model, GammaPackage.Literals.EVENT_PASSING, GammaValidator.INCOMPATIBLE_EVENT_PASSING)
    }

    @Test
    fun `an event passing to an unresolved event is not compared`() {
        val model = eventPassing("in event first(value : integer)", "in event first", "samples.first -> signals.missing")

        validationTestHelper.assertNoIssue(model, GammaPackage.Literals.EVENT_PASSING, GammaValidator.INCOMPATIBLE_EVENT_PASSING)
    }

    @Test
    fun `an event passing between any events pairs the input events of the ports in order`() {
        val model = parseHelper.parse(
            """
                package test
                interface Samples {
                    in event first(value : integer)
                    in event second
                }
                interface Signals {
                    in event first
                    in event second(value : integer)
                }
                statechart Receiver [
                    port signals : provides Signals
                ] {
                }
                adapter Buffered of component receiver : Receiver [
                    port samples : provides Samples
                ] {
                    when any / run
                    queue messages (priority = 1, capacity = 2) {
                        samples.any -> signals.any
                    }
                }
            """.trimIndent(),
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.EVENT_PASSING, GammaValidator.INCOMPATIBLE_EVENT_PASSING)
    }

    @Test
    fun `an event passing between any events of ports with the same parameters is accepted`() {
        val model = parseHelper.parse(
            """
                package test
                interface Samples {
                    in event first(value : integer)
                    in event second
                }
                interface Signals {
                    in event start(count : integer)
                    in event stop
                }
                statechart Receiver [
                    port signals : provides Signals
                ] {
                }
                adapter Buffered of component receiver : Receiver [
                    port samples : provides Samples
                ] {
                    when any / run
                    queue messages (priority = 1, capacity = 2) {
                        samples.any -> signals.any
                    }
                }
            """.trimIndent(),
        )

        validationTestHelper.assertNoErrors(model)
    }

    @Test
    fun `a required port is on a channel or in a binding, never both`() {
        val model = channelledComposite(
            "cascade",
            "out event second",
            """
                channel [receiver.signals] -o)- [sender.signals]
                bind outer -> sender.signals
            """,
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.CHANNEL, GammaValidator.PORT_IN_CHANNEL_AND_BINDING, "either in a channel or a port binding")
    }

    @Test
    fun `a provided port of an output-only interface may be on a channel and in a binding`() {
        val model = channelledComposite(
            "sync",
            "out event second",
            """
                channel [receiver.signals] -o)- [sender.signals]
                bind outer -> receiver.signals
            """,
        )

        validationTestHelper.assertNoIssue(model, GammaPackage.Literals.CHANNEL, GammaValidator.PORT_IN_CHANNEL_AND_BINDING)
    }

    private fun constrained(component: String): GammaRoot {
        return parseHelper.parse(
            """
                package test
                statechart Machine {
                    region Main {
                        initial Start
                        state Idle
                    }
                    transition from Start to Idle
                }
                $component
            """.trimIndent(),
        )
    }

    @Test
    fun `a statechart, a synchronous and a cascade composite take a scheduling constraint`() {
        val model = constrained(
            """
                statechart Constrained {
                    scheduling-constraint {
                        minimum-orchestrating-period : 0 ms
                        maximum-orchestrating-period : 1 s
                    }
                }
                sync System {
                    component machine : Machine
                    scheduling-constraint {
                        minimum-orchestrating-period : 1 s
                        maximum-orchestrating-period : 1000 ms
                    }
                }
                cascade Chain {
                    component machine : Machine
                    scheduling-constraint {
                        minimum-orchestrating-period : 1 s
                        maximum-orchestrating-period : 2 s
                    }
                }
            """,
        )

        validationTestHelper.assertNoErrors(model)
    }

    @Test
    fun `a scheduling constraint's maximum period is not below its minimum`() {
        val model = constrained(
            """
                sync System {
                    component machine : Machine
                    scheduling-constraint {
                        minimum-orchestrating-period : 1 s
                        maximum-orchestrating-period : 999 ms
                    }
                }
            """,
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.SCHEDULING_CONSTRAINT, GammaValidator.MAXIMUM_PERIOD_BELOW_MINIMUM)
    }

    @Test
    fun `a period is not negative`() {
        val model = constrained(
            """
                sync System {
                    component machine : Machine
                    scheduling-constraint {
                        minimum-orchestrating-period : - 1 s
                        maximum-orchestrating-period : 1 s
                    }
                }
            """,
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.SCHEDULING_CONSTRAINT, GammaValidator.NEGATIVE_TIME)
    }

    @Test
    fun `a component holds one scheduling constraint`() {
        val model = constrained(
            """
                sync System {
                    component machine : Machine
                    scheduling-constraint {
                        minimum-orchestrating-period : 1 s
                        maximum-orchestrating-period : 1 s
                    }
                    scheduling-constraint {
                        minimum-orchestrating-period : 2 s
                        maximum-orchestrating-period : 2 s
                    }
                }
            """,
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.SCHEDULING_CONSTRAINT, GammaValidator.SEVERAL_SCHEDULING_CONSTRAINTS)
    }

    @Test
    fun `an asynchronous component takes no scheduling constraint`() {
        val model = constrained(
            """
                @Asynchronous
                statechart Receiver {
                    scheduling-constraint {
                        minimum-orchestrating-period : 1 s
                        maximum-orchestrating-period : 1 s
                    }
                }
                adapter Buffered of component machine : Machine {
                    when any / run
                    scheduling-constraint {
                        minimum-orchestrating-period : 1 s
                        maximum-orchestrating-period : 1 s
                    }
                }
            """,
        )

        validationTestHelper.assertError(model, GammaPackage.Literals.SCHEDULING_CONSTRAINT, GammaValidator.ASYNCHRONOUS_SCHEDULING_CONSTRAINT, "'Receiver' is an asynchronous component")
        validationTestHelper.assertError(model, GammaPackage.Literals.SCHEDULING_CONSTRAINT, GammaValidator.ASYNCHRONOUS_SCHEDULING_CONSTRAINT, "'Buffered' is an asynchronous component")
    }
}
