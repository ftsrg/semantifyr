/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma

import com.google.inject.Inject
import hu.bme.mit.semantifyr.backend.witness.Fraction
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ArithmeticUnaryOperator
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ComparisonOperator
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.EventTrigger
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ExecutionTrace
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.FiredTransitionExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.LiteralBoolean
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.LiteralInteger
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.RaiseEventAct
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ResetAct
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.ScheduleAct
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.StateReferenceExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.Step
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.TimeElapseAct
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.VariableReferenceExpression
import hu.bme.mit.semantifyr.frontends.gamma.lang.tests.InjectWithGamma
import hu.bme.mit.semantifyr.frontends.gamma.reader.GammaReader
import hu.bme.mit.semantifyr.frontends.gamma.trace.GammaTraceException
import hu.bme.mit.semantifyr.frontends.gamma.trace.GammaTraceGenerator
import hu.bme.mit.semantifyr.frontends.gamma.trace.GammaTraceRole
import hu.bme.mit.semantifyr.verifier.ObservedProperty
import hu.bme.mit.semantifyr.verifier.ObservedTransition
import hu.bme.mit.semantifyr.verifier.ReportAnnotation
import hu.bme.mit.semantifyr.verifier.ReportCall
import hu.bme.mit.semantifyr.verifier.ReportInitialEntry
import hu.bme.mit.semantifyr.verifier.ReportObservation
import hu.bme.mit.semantifyr.verifier.ReportPropertyValue
import hu.bme.mit.semantifyr.verifier.ReportState
import hu.bme.mit.semantifyr.verifier.ReportStep
import hu.bme.mit.semantifyr.verifier.ReportTrace
import hu.bme.mit.semantifyr.verifier.ReportType
import hu.bme.mit.semantifyr.verifier.ReportTypeKind
import hu.bme.mit.semantifyr.verifier.ReportValue
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.nio.file.Path
import kotlin.io.path.Path

@InjectWithGamma
class GammaTraceGeneratorTest {

    @Inject
    private lateinit var gammaReader: GammaReader

    @Inject
    private lateinit var gammaCompiler: GammaCompiler

    @Inject
    private lateinit var gammaTraceGenerator: GammaTraceGenerator

    @TempDir
    private lateinit var temporaryDirectory: Path

    private val events = TracedCase("Events.gamma", "BothEventsOfAPortAreRaisedInOneStep")
    private val triggers = TracedCase("Triggers.gamma", "TransitionOnTheSecondTriggerFires")

    @Test
    fun `a raise of an event with parameters is an act without its value`() {
        val trace = generate(
            TracedCase("Parameters.gamma", "EnvironmentChoosesTheParameterWithTheRaise"),
            calls = listOf(received("root.component._measure.interface._level")),
        )

        val act = trace.steps.last().acts.filterIsInstance<RaiseEventAct>().single()
        assertThat(listOf(act.port.name, act.event.name)).containsExactly("measure", "level")
        assertThat(act.arguments).isEmpty()
    }

    @Test
    fun `a cascade's input is an act on its own port and an inner raise is asserted on the raising instance's port`() {
        val trace = generate(
            TracedCase("Cascade.gamma", "EarlierInstanceSeesTheReplyInALaterCycle"),
            calls = listOf(
                received("root.component._asker._control.interface._start"),
                raised("root.component._asker._link.interface._ask"),
            ),
            values = listOf(
                activeState("root.component._asker._Main._Sent"),
                activeState("root.component._answerer._Main._Asked"),
            ),
        )

        val step = trace.steps.last()
        val act = step.acts.filterIsInstance<RaiseEventAct>().single()
        assertThat(listOf(act.instance, act.port.name, act.event.name)).containsExactly(null, "control", "start")
        val raise = step.asserts.filterIsInstance<RaiseEventAct>().single()
        assertThat(listOf(raise.instance.instance.name, raise.port.name, raise.event.name)).containsExactly("asker", "link", "ask")
        assertThat(assertedStates(step)).containsExactly("Main.Sent", "Main.Asked")
    }

    @Test
    fun `the trace has a step per report step after an initialization step that resets`() {
        val trace = generate(events, steps = listOf(ReportedStep(), ReportedStep()))

        assertThat(
            trace.steps.map {
                actTypes(it)
            },
        ).containsExactly(
            listOf(ResetAct::class.java),
            listOf(ScheduleAct::class.java),
            listOf(ScheduleAct::class.java),
        )
    }

    @Test
    fun `the steps of the system up to a step end make one step of the component`() {
        val trace = generate(
            events,
            steps = listOf(
                ReportedStep(listOf(received("root.component._control.interface._start")), listOf(stepEnd(false), activeState("root.component._Main._Idle"))),
                ReportedStep(listOf(fired("root.component.transition_Idle_to_Sent")), listOf(stepEnd(true), activeState("root.component._Main._Sent"))),
                ReportedStep(emptyList(), listOf(stepEnd(true), activeState("root.component._Main._Sent"))),
            ),
            elapsed = Fraction.of(1),
        )

        assertThat(trace.steps).hasSize(3)
        val joined = trace.steps[1]
        assertThat(actTypes(joined)).containsExactly(RaiseEventAct::class.java, TimeElapseAct::class.java, ScheduleAct::class.java)
        assertThat(elapse(joined)).isEqualTo("2000/1")
        assertThat(joined.asserts.filterIsInstance<FiredTransitionExpression>()).hasSize(1)
        assertThat(assertedStates(joined)).containsExactly("Main.Sent")
    }

    @Test
    fun `a region without an active state asserts none`() {
        val trace = generate(
            TracedCase("History.gamma", "TransitionToTheHistoryNodeRestoresTheLastState"),
            values = listOf(
                activeState("root.component._Main._Paused"),
                value("root.component._Main._Working._Progress", GammaTraceRole.ActiveState, ReportValue.Null),
            ),
        )

        assertThat(assertedStates(trace.steps.last())).containsExactly("Main.Paused")
    }

    @Test
    fun `an observed property or call without a role of a Gamma trace is passed over`() {
        val trace = generate(
            events,
            calls = listOf(ReportCall("root.component", UNKNOWN, mapOf("event" to ReportValue.Text("root.component._control.interface._start")), emptyList())),
            values = listOf(
                activeState("root.component._Main._Idle"),
                ReportPropertyValue("root.component", UNKNOWN, ReportValue.Integer(1)),
            ),
        )

        val step = trace.steps.last()
        assertThat(actTypes(step)).containsExactly(ScheduleAct::class.java)
        assertThat(step.asserts).hasSize(1)
        assertThat(assertedStates(step)).containsExactly("Main.Idle")
    }

    @Test
    fun `a value the report marks absent is asserted nowhere`() {
        val trace = generate(
            triggers,
            values = listOf(activeState("root.component._Main._Active")),
            absent = listOf(ReportObservation("root.component._entered", propertyName(GammaTraceRole.VariableValue))),
        )

        assertThat(trace.steps.last().asserts).hasSize(1)
        assertThat(assertedStates(trace.steps.last())).containsExactly("Main.Active")
    }

    @Test
    fun `a constant value is asserted in every state`() {
        val trace = generate(
            triggers,
            constants = listOf(variableValue("root.component._entered", ReportValue.Integer(2))),
        )

        assertThat(trace.steps).hasSize(2).allSatisfy {
            assertThat(it.asserts.filterIsInstance<ComparisonOperator>()).hasSize(1)
        }
    }

    @Test
    fun `a step's elapsed time is an elapse in milliseconds of the model's unit before the schedule`() {
        val trace = generate(
            events,
            calls = listOf(received("root.component._control.interface._start")),
            elapsed = Fraction.of(3),
            timeUnitMilliseconds = 500,
        )

        val step = trace.steps.last()
        assertThat(actTypes(step)).containsExactly(RaiseEventAct::class.java, TimeElapseAct::class.java, ScheduleAct::class.java)
        assertThat(elapse(step)).isEqualTo("1500/1")
    }

    @Test
    fun `a fractional elapsed time is an elapse of exact milliseconds with a denominator`() {
        val trace = generate(events, elapsed = Fraction.of(1, 3))

        assertThat(elapse(trace.steps.last())).isEqualTo("1000/3")
    }

    @Test
    fun `an observed duration takes the place of the elapsed time`() {
        val trace = generate(
            events,
            values = listOf(value("root", GammaTraceRole.StepDuration, ReportValue.Integer(3))),
            elapsed = Fraction.of(1),
        )

        assertThat(elapse(trace.steps.last())).isEqualTo("3000/1")
    }

    @Test
    fun `an observed duration the report marks absent leaves the elapse out`() {
        val trace = generate(
            events,
            absent = listOf(ReportObservation("root", propertyName(GammaTraceRole.StepDuration))),
            elapsed = Fraction.of(1),
        )

        assertThat(actTypes(trace.steps.last())).containsExactly(ScheduleAct::class.java)
    }

    @Test
    fun `a step that passes no time has no elapse`() {
        val trace = generate(events)

        assertThat(actTypes(trace.steps.last())).containsExactly(ScheduleAct::class.java)
    }

    @Test
    fun `a time of an unknown unit is no elapse`() {
        val trace = generate(events, elapsed = Fraction.of(1), timeUnitMilliseconds = null)

        assertThat(actTypes(trace.steps.last())).containsExactly(ScheduleAct::class.java)
    }

    @Test
    fun `a generated trace asserts no unraised event`() {
        val trace = generate(events, calls = listOf(fired("root.component.transition_Idle_to_Sent")))

        assertThat(trace.steps.last().asserts.filterIsInstance<RaiseEventAct>()).isEmpty()
    }

    @Test
    fun `a fired transition is asserted by its source and target`() {
        val trace = generate(events, calls = listOf(fired("root.component.transition_Idle_to_Sent")))

        val fired = trace.steps.last().asserts.filterIsInstance<FiredTransitionExpression>().single()
        assertThat(listOf(fired.from.name, fired.to.name)).containsExactly("Idle", "Sent")
        assertThat(fired.trigger).isNull()
    }

    @Test
    fun `a fired transition among transitions of the same source and target names its trigger`() {
        val trace = generate(triggers, calls = listOf(fired("root.component.transition_Idle_to_Active_on_control_second")))

        val fired = trace.steps.last().asserts.filterIsInstance<FiredTransitionExpression>().single()
        val trigger = fired.trigger as EventTrigger
        assertThat(listOf(trigger.port.name, trigger.event.name)).containsExactly("control", "second")
    }

    @Test
    fun `an integer variable is asserted equal to its value`() {
        val trace = generate(triggers, values = listOf(variableValue("root.component._entered", ReportValue.Integer(2))))

        val comparison = trace.steps.last().asserts.filterIsInstance<ComparisonOperator>().single()
        assertThat((comparison.left as VariableReferenceExpression).variable.name).isEqualTo("entered")
        assertThat((comparison.right as LiteralInteger).value).isEqualTo(2)
    }

    @Test
    fun `a negative integer value is the minus of its magnitude`() {
        val trace = generate(triggers, values = listOf(variableValue("root.component._entered", ReportValue.Integer(-3))))

        val comparison = trace.steps.last().asserts.filterIsInstance<ComparisonOperator>().single()
        val negated = comparison.right as ArithmeticUnaryOperator
        assertThat((negated.body as LiteralInteger).value).isEqualTo(3)
    }

    @Test
    fun `a variable typed by an alias of boolean is asserted equal to its value`() {
        val trace = generate(
            TracedCase("BooleanAlias.gamma", "FlagIsWritten", RESOURCES),
            values = listOf(variableValue("root.component._written", ReportValue.Bool(true))),
        )

        val comparison = trace.steps.last().asserts.filterIsInstance<ComparisonOperator>().single()
        assertThat((comparison.right as LiteralBoolean).isValue).isTrue()
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unreadableObservations")
    fun `a role whose value has no Gamma counterpart is a trace error`(
        message: String,
        calls: List<ReportCall>,
        values: List<ReportPropertyValue>,
    ) {
        assertThatThrownBy {
            generate(triggers, calls = calls, values = values)
        }.isInstanceOf(GammaTraceException::class.java).hasMessage(message)
    }

    @Test
    fun `an elapsed time no elapse can hold is a trace error`() {
        assertThatThrownBy {
            generate(events, elapsed = Fraction.of(Int.MAX_VALUE.toLong()))
        }.isInstanceOf(GammaTraceException::class.java).hasMessage("The elapsed time of 2147483647000 ms does not fit an elapse")
    }

    private fun assertedStates(step: Step): List<String> {
        return step.asserts.filterIsInstance<StateReferenceExpression>().map {
            "${it.region.name}.${it.state.name}"
        }
    }

    private fun actTypes(step: Step): List<Class<*>> {
        return step.acts.map {
            it.eClass().instanceClass
        }
    }

    private fun elapse(step: Step): String {
        val elapse = step.acts.filterIsInstance<TimeElapseAct>().single()
        return "${elapse.time}/${elapse.denominator}"
    }

    private fun generate(
        tracedCase: TracedCase,
        calls: List<ReportCall> = emptyList(),
        values: List<ReportPropertyValue> = emptyList(),
        steps: List<ReportedStep> = listOf(ReportedStep(calls, values)),
        constants: List<ReportPropertyValue> = emptyList(),
        absent: List<ReportObservation> = emptyList(),
        elapsed: Fraction = Fraction.ZERO,
        timeUnitMilliseconds: Int? = 1000,
    ): ExecutionTrace {
        val gammaPackage = gammaReader.readGammaFile(tracedCase.directory.resolve(tracedCase.modelFile).toFile())
        val nameMap = gammaCompiler.compile(gammaPackage, temporaryDirectory.resolve("model.semantifyr"))
        val verificationCase = gammaPackage.verificationCases.single {
            it.name == tracedCase.caseName
        }
        val timeUnit = timeUnitMilliseconds?.let {
            value("root", GammaTraceRole.TimeUnit, ReportValue.Integer(it))
        }
        val trace = ReportTrace(
            transitions = GammaTraceRole.entries.map {
                ObservedTransition(transitionName(it), emptyList(), listOf(annotation(it)))
            } + ObservedTransition(UNKNOWN, emptyList(), listOf(ReportAnnotation(UNKNOWN, emptyMap()))),
            variables = emptyList(),
            initial = ReportInitialEntry(0, emptyList()),
            states = (listOf(steps.last()) + steps).map {
                ReportState(emptyMap(), it.values)
            },
            steps = steps.mapIndexed { index, step ->
                ReportStep(index, index + 1, elapsed, step.calls)
            },
            properties = GammaTraceRole.entries.map {
                ObservedProperty(propertyName(it), ANY_TYPE, listOf(annotation(it)))
            } + ObservedProperty(UNKNOWN, ANY_TYPE, listOf(ReportAnnotation(UNKNOWN, emptyMap()))),
            constants = constants + listOfNotNull(timeUnit),
            absent = absent,
        )
        return gammaTraceGenerator.generate(verificationCase, trace, nameMap)
    }

    private class TracedCase(
        val modelFile: String,
        val caseName: String,
        val directory: Path = SEMANTICS,
    )

    private class ReportedStep(
        val calls: List<ReportCall> = emptyList(),
        val values: List<ReportPropertyValue> = emptyList(),
    )

    companion object {
        private val SEMANTICS = Path("..", "models", "semantics")
        private val RESOURCES = Path("src", "test", "resources", "hu", "bme", "mit", "semantifyr", "frontends", "gamma", "GammaTraceGeneratorTest")
        private val ANY_TYPE = ReportType(ReportTypeKind.Datatype, "semantifyr::any")
        private const val UNKNOWN = "library::Unknown::observed"

        private fun annotation(role: GammaTraceRole): ReportAnnotation {
            return ReportAnnotation(role.annotationName, emptyMap())
        }

        private fun propertyName(role: GammaTraceRole): String {
            return "library::Observed::property$role"
        }

        private fun transitionName(role: GammaTraceRole): String {
            return "library::Observed::transition$role"
        }

        private fun received(event: String): ReportCall {
            return ReportCall("root", transitionName(GammaTraceRole.ReceivedEvent), mapOf("event" to ReportValue.Text(event)), emptyList())
        }

        private fun raised(event: String): ReportCall {
            return ReportCall("root", transitionName(GammaTraceRole.RaisedEvent), mapOf("event" to ReportValue.Text(event)), emptyList())
        }

        private fun fired(transition: String): ReportCall {
            return ReportCall(transition, transitionName(GammaTraceRole.FiredTransition), emptyMap(), emptyList())
        }

        private fun value(
            self: String,
            role: GammaTraceRole,
            value: ReportValue,
        ): ReportPropertyValue {
            return ReportPropertyValue(self, propertyName(role), value)
        }

        private fun activeState(state: String): ReportPropertyValue {
            return value(state.substringBeforeLast('.'), GammaTraceRole.ActiveState, ReportValue.Text(state))
        }

        private fun variableValue(variable: String, value: ReportValue): ReportPropertyValue {
            return value(variable, GammaTraceRole.VariableValue, value)
        }

        private fun stepEnd(ends: Boolean): ReportPropertyValue {
            return value("root", GammaTraceRole.StepEnd, ReportValue.Bool(ends))
        }

        @JvmStatic
        fun unreadableObservations(): List<Arguments> {
            return listOf(
                Arguments.of(
                    "The active state of 'root.component._Main' is no Gamma state",
                    emptyList<ReportCall>(),
                    listOf(activeState("root.component._Main.hidden")),
                ),
                Arguments.of(
                    "'root.component._Main', whose value is observed, is no Gamma variable",
                    emptyList<ReportCall>(),
                    listOf(variableValue("root.component._Main", ReportValue.Integer(1))),
                ),
                Arguments.of(
                    "Variable 'entered' holds Bool(value=true), not an integer",
                    emptyList<ReportCall>(),
                    listOf(variableValue("root.component._entered", ReportValue.Bool(true))),
                ),
                Arguments.of(
                    "Variable 'entered' holds -2147483648, which has no literal",
                    emptyList<ReportCall>(),
                    listOf(variableValue("root.component._entered", ReportValue.Integer(Int.MIN_VALUE))),
                ),
                Arguments.of(
                    "The fired 'root.component._Main' is no Gamma transition",
                    listOf(fired("root.component._Main")),
                    emptyList<ReportPropertyValue>(),
                ),
                Arguments.of(
                    "The call of 'library::Observed::transitionRaisedEvent' on 'root' names no one Gamma event",
                    listOf(raised("root.component._Main")),
                    emptyList<ReportPropertyValue>(),
                ),
            )
        }
    }
}
