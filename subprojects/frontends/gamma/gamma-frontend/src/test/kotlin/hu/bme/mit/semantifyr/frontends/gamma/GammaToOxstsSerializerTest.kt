/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.gamma

import com.google.inject.Inject
import com.google.inject.Provider
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.GammaModelPackage
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.LiteralInteger
import hu.bme.mit.semantifyr.frontends.gamma.lang.gamma.impl.LiteralExpressionImpl
import hu.bme.mit.semantifyr.frontends.gamma.lang.tests.InjectWithGamma
import hu.bme.mit.semantifyr.frontends.gamma.serialization.GammaNameMap
import hu.bme.mit.semantifyr.frontends.gamma.serialization.GammaToOxstsSerializer
import hu.bme.mit.semantifyr.frontends.gamma.serialization.UnmappedGammaConstructException
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.util.EcoreUtil
import org.eclipse.xtext.EcoreUtil2
import org.eclipse.xtext.nodemodel.ICompositeNode
import org.eclipse.xtext.resource.XtextResourceSet
import org.eclipse.xtext.testing.util.ParseHelper
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.util.stream.Stream

@InjectWithGamma
class GammaToOxstsSerializerTest {

    @Inject
    private lateinit var parseHelper: ParseHelper<GammaModelPackage>

    @Inject
    private lateinit var resourceSetProvider: Provider<XtextResourceSet>

    private fun oxstsLines(source: String): List<String> {
        val gammaPackage = parseHelper.parse(source)
        EcoreUtil.resolveAll(gammaPackage)
        assertThat(gammaPackage.eResource().errors).isEmpty()
        return GammaToOxstsSerializer(GammaNameMap(), GammaCompiler.timeUnitMilliseconds(gammaPackage)).transformToOxsts(gammaPackage).lines().map {
            it.trim()
        }
    }

    private fun statechartLines(body: String, annotation: String = ""): List<String> {
        return oxstsLines(
            """
                package test
                interface Control {
                    in event start
                    out event done
                }
                $annotation
                statechart Machine [
                    port control : provides Control
                ] {
                    var count : integer := 0
                    var flag : boolean
                    timeout delay
                    region Main {
                        state Idle
                        state Busy
                        initial MainInitial
                    }
                    transition from MainInitial to Idle
                    $body
                }
            """.trimIndent(),
        )
    }

    private fun systemLines(system: String, verificationCases: String = ""): List<String> {
        return oxstsLines(
            """
                package test
                interface Control {
                    in event start
                }
                statechart Leader [
                    port control : requires Control,
                    port workerControl : provides Control
                ] {
                    var count : integer := 0
                    region Main {
                        initial MainInitial
                        state Idle
                    }
                    transition from MainInitial to Idle
                }
                statechart Worker [
                    port control : requires Control
                ] {
                    region Main {
                        initial MainInitial
                        state Idle
                    }
                    transition from MainInitial to Idle
                }
                $system
                $verificationCases
            """.trimIndent(),
        )
    }

    private val system = """
        sync System [
            port control : requires Control,
            port spare : provides Control
        ] {
            component leader : Leader
            component worker : Worker
            bind control -> leader.control
            channel [ leader.workerControl ] -o)- [ worker.control ]
        }
    """.trimIndent()

    @Test
    fun `a package imports the gamma semantic library`() {
        val lines = oxstsLines("package test")

        assertThat(lines).containsSequence(
            "package _test",
            "",
            "import semantifyr::gamma::expressions",
            "import semantifyr::gamma::variables",
            "import semantifyr::gamma::statecharts",
            "import semantifyr::gamma::components",
            "import semantifyr::gamma::triggers",
            "import semantifyr::gamma::actions",
            "import semantifyr::gamma::events",
            "import semantifyr::gamma::ports",
            "import semantifyr::gamma::verification",
        )
    }

    @Test
    fun `every Gamma name is marked, so none equals a library member or an OXSTS keyword`() {
        val lines = oxstsLines(
            """
                package statecharts::components
                statechart Statechart {
                    region main {
                        initial regions
                        state class
                    }
                    transition from regions to class
                }
            """.trimIndent(),
        )

        assertThat(lines).containsSequence(
            "package _statecharts::_components",
        )
        assertThat(lines).containsSequence(
            "class _Statechart : Statechart {",
        )
        assertThat(lines).containsSequence(
            "contains _main: Region subsets regions {",
            "contains initial_regions: InitialState subsets initialStates",
            "contains _class: State subsets states {",
            "}",
            "}",
            "contains transition_regions_to_class: Transition subsets transitions {",
            "redefine refers from: StateNode = _main.initial_regions",
            "redefine refers to: StateNode = _main._class",
            "redefine refers priority: int = 0",
        )
    }

    @Test
    fun `each Gamma package is an OXSTS package of its own and each import an OXSTS import`() {
        val resourceSet = resourceSetProvider.get()
        parseHelper.parse(
            """
                package library::control
                interface Control {
                    in event start
                }
            """.trimIndent(),
            URI.createURI("control.gamma"),
            resourceSet,
        )
        val gammaPackage = parseHelper.parse(
            """
                package test::machine
                import library::control
                statechart Machine [
                    port Control : provides Control
                ] {
                }
            """.trimIndent(),
            URI.createURI("machine.gamma"),
            resourceSet,
        )
        EcoreUtil.resolveAll(resourceSet)

        val lines = GammaToOxstsSerializer(GammaNameMap(), GammaCompiler.timeUnitMilliseconds(gammaPackage)).transformToOxsts(gammaPackage).lines().map {
            it.trim()
        }

        assertThat(lines.first()).isEqualTo("package _test::_machine")
        assertThat(lines).contains("import _library::_control")
        assertThat(lines).containsSequence(
            "contains _Control: ProvidedPort subsets ports {",
            "redefine contains interface: _library::_control::_Control",
        )
        assertThat(lines).noneMatch {
            it.startsWith("class _Control")
        }
    }

    @Test
    fun `an interface contains its events, each with its direction, its position and a global declaration of its own`() {
        val lines = oxstsLines(
            """
                package test
                interface Control {
                    in event start
                    out event done
                }
            """.trimIndent(),
        )

        assertThat(lines).containsSequence(
            "global containment declaration__Control__start: EventDeclaration",
            "global containment declaration__Control__done: EventDeclaration",
        )
        assertThat(lines).containsSequence(
            "class _Control : Interface {",
            "contains _start: Event subsets events {",
            "redefine refers declaration: EventDeclaration = _test::declaration__Control__start",
            "redefine refers direction: EventDirection = EventDirection::In",
            "redefine refers index: int = 0",
            "}",
            "contains _done: Event subsets events {",
            "redefine refers declaration: EventDeclaration = _test::declaration__Control__done",
            "redefine refers direction: EventDirection = EventDirection::Out",
            "redefine refers index: int = 1",
            "}",
            "}",
        )
    }

    @Test
    fun `a statechart contains its provided and required ports with their interface`() {
        val lines = oxstsLines(
            """
                package test
                interface Control {
                    in event start
                }
                statechart Machine [
                    port command : provides Control,
                    port control : requires Control
                ] {
                }
            """.trimIndent(),
        )

        assertThat(lines).containsSequence(
            "contains _command: ProvidedPort subsets ports {",
            "redefine contains interface: _test::_Control",
            "}",
            "contains _control: RequiredPort subsets ports {",
            "redefine contains interface: _test::_Control",
            "}",
            "}",
        )
    }

    @Test
    fun `a statechart without annotations redefines every variant to Gamma's default`() {
        val lines = statechartLines("")

        assertThat(lines).containsSequence(
            "class _Machine : Statechart {",
            "redefine refers regionSchedule: RegionSchedule = RegionSchedule::TopDown",
            "redefine refers transitionPriority: TransitionPriority = TransitionPriority::Off",
            "redefine refers guardEvaluation: GuardEvaluation = GuardEvaluation::OnTheFly",
        )
    }

    @Test
    fun `each statechart annotation redefines the variant the library reads`() {
        val lines = statechartLines(
            "",
            annotation = """
                @RegionSchedule = bottom-up
                @TransitionPriority = order-based
                @GuardEvaluation = beginning-of-step
            """.trimIndent(),
        )

        assertThat(lines).containsSequence(
            "class _Machine : Statechart {",
            "redefine refers regionSchedule: RegionSchedule = RegionSchedule::BottomUp",
            "redefine refers transitionPriority: TransitionPriority = TransitionPriority::OrderBased",
            "redefine refers guardEvaluation: GuardEvaluation = GuardEvaluation::BeginningOfStep",
        )
    }

    @Test
    fun `a written priority is emitted whatever the statechart's priority is`() {
        val transition = "transition (2) from Idle to Busy when control.start"
        val valueBased = statechartLines(transition, annotation = "@TransitionPriority = value-based")
        val off = statechartLines(transition)

        assertThat(valueBased).contains("redefine refers priority: int = 2")
        assertThat(off).contains("redefine refers priority: int = 2")
    }

    @Test
    fun `a variable is contained with its type and default value`() {
        val lines = statechartLines("")

        assertThat(lines).containsSequence(
            "contains _count: IntegerVariable subsets variables {",
            "redefine refers defaultValue: int = 0",
            "}",
            "contains _flag: BooleanVariable subsets variables {",
            "}",
        )
    }

    @Test
    fun `a literal the serializer does not know is named with its place`() {
        val gammaPackage = parseHelper.parse(
            """
                package test
                statechart Machine {
                    var count : integer
                    region Main {
                        state Idle
                        state Busy
                        initial MainInitial
                    }
                    transition from MainInitial to Idle
                    transition from Idle to Busy [ count < 3 ]
                }
            """.trimIndent(),
            URI.createURI("test.gamma"),
            resourceSetProvider.get(),
        )
        EcoreUtil.resolveAll(gammaPackage)
        assertThat(gammaPackage.eResource().errors).isEmpty()
        val literal = EcoreUtil2.getAllContentsOfType(gammaPackage, LiteralInteger::class.java).single()
        val unknownLiteral = object : LiteralExpressionImpl() {}
        val nodes = literal.eAdapters().filter {
            it is ICompositeNode
        }
        literal.eAdapters().removeAll(nodes)
        unknownLiteral.eAdapters().addAll(nodes)
        EcoreUtil.replace(literal, unknownLiteral)

        assertThatThrownBy {
            GammaToOxstsSerializer(GammaNameMap(), GammaCompiler.timeUnitMilliseconds(gammaPackage)).transformToOxsts(gammaPackage)
        }.isInstanceOf(IllegalStateException::class.java).hasMessage("test.gamma:10: the literal of type LiteralExpression is not supported")
    }

    @Test
    fun `every time value is written in the greatest unit all of them are a whole number of`() {
        val lines = oxstsLines(model("TimeValues.gamma"))

        assertThat(lines).containsSequence(
            "redefine refers timeout: Timeout = _short",
            "redefine refers value: int = 3",
            "}",
            "contains entry_set_long: SetTimeoutAction subsets entryActions {",
            "redefine refers timeout: Timeout = _long",
            "redefine refers value: int = 4",
            "}",
        )
        assertThat(lines).containsSequence(
            "contains _ticker: Clock subsets clocks {",
            "redefine refers rate: int = 6",
            "}",
        )
    }

    @Test
    fun `a region contains its state nodes and the statechart its transitions`() {
        val lines = statechartLines("")

        assertThat(lines).containsSequence(
            "contains _Main: Region subsets regions {",
            "contains initial_MainInitial: InitialState subsets initialStates",
            "contains _Idle: State subsets states {",
            "}",
            "contains _Busy: State subsets states {",
            "}",
            "}",
            "contains transition_MainInitial_to_Idle: Transition subsets transitions {",
            "redefine refers from: StateNode = _Main.initial_MainInitial",
            "redefine refers to: StateNode = _Main._Idle",
            "redefine refers priority: int = 0",
            "}",
        )
    }

    @Test
    fun `a state contains its entry and exit actions`() {
        val lines = oxstsLines(model("EntryAndExitActions.gamma"))

        assertThat(lines).containsSequence(
            "contains _Idle: State subsets states {",
            "contains entry_assign_count: AssignmentAction subsets entryActions {",
            "redefine refers variable: Variable = _count",
            "redefine contains expression: LiteralIntegerExpression {",
            "redefine refers value: int = 1",
            "}",
            "}",
            "contains exit_raise_control_done: RaiseEventAction subsets exitActions {",
            "redefine refers port: Port = _control",
            "redefine refers declaration: EventDeclaration = _test::declaration__Control__done",
            "}",
            "}",
        )
    }

    @Test
    fun `a state contains its nested regions`() {
        val lines = oxstsLines(
            """
                package test
                statechart Machine {
                    region Main {
                        state Outer {
                            region Inner {
                                state Nested
                                initial InnerInitial
                            }
                        }
                        initial MainInitial
                    }
                    transition from InnerInitial to Nested
                    transition from MainInitial to Outer
                }
            """.trimIndent(),
        )

        assertThat(lines).containsSequence(
            "contains _Outer: State subsets states {",
            "contains _Inner: Region subsets regions {",
            "contains initial_InnerInitial: InitialState subsets initialStates",
            "contains _Nested: State subsets states {",
            "}",
            "}",
            "}",
        )
    }

    @Test
    fun `transitions between the same states are told apart by their triggers`() {
        val lines = statechartLines(
            """
                transition from Idle to Busy when control.start
                transition from Idle to Busy when timeout delay
            """.trimIndent(),
        )

        assertThat(lines).contains(
            "contains transition_Idle_to_Busy_on_control_start: Transition subsets transitions {",
            "contains transition_Idle_to_Busy_on_delay: Transition subsets transitions {",
        )
    }

    @Test
    fun `transitions that still collide are numbered in model order`() {
        val lines = statechartLines(
            """
                transition from Idle to Busy
                transition from Idle to Busy
            """.trimIndent(),
        )

        assertThat(lines).contains(
            "contains transition_Idle_to_Busy: Transition subsets transitions {",
            "contains transition_Idle_to_Busy_2: Transition subsets transitions {",
        )
    }

    @Test
    fun `a transition with an id is named by it`() {
        val lines = statechartLines(
            """
                @(Start)
                transition from Idle to Busy when control.start
            """.trimIndent(),
        )

        assertThat(lines).contains("contains _Start: Transition subsets transitions {")
    }

    @Test
    fun `a transition refers to its source and target states`() {
        val lines = statechartLines("transition from Idle to Busy")

        assertThat(lines).containsSequence(
            "contains transition_Idle_to_Busy: Transition subsets transitions {",
            "redefine refers from: StateNode = _Main._Idle",
            "redefine refers to: StateNode = _Main._Busy",
            "redefine refers priority: int = 0",
            "}",
        )
    }

    @Test
    fun `the transitions of every region are in the order the statechart declares them`() {
        val lines = oxstsLines(model("CrossRegionTransitions.gamma"))

        assertThat(lines).containsSubsequence(
            "class _Machine : Statechart {",
            "contains transition_Outside_to_Second: Transition subsets transitions {",
            "redefine refers from: StateNode = _Main._Outside",
            "redefine refers to: StateNode = _Main._Parent._Left._Second",
            "contains transition_First_to_Outside: Transition subsets transitions {",
            "redefine refers from: StateNode = _Main._Parent._Left._First",
            "redefine refers to: StateNode = _Main._Outside",
        )
    }

    @Test
    fun `an event trigger refers to the port and the event of its interface`() {
        val lines = statechartLines("transition from Idle to Busy when control.start")

        assertThat(lines).containsSequence(
            "redefine contains trigger: EventTrigger {",
            "redefine refers port: Port = _control",
            "redefine refers declaration: EventDeclaration = _test::declaration__Control__start",
            "}",
        )
    }

    @Test
    fun `a timeout trigger refers to the timeout`() {
        val lines = statechartLines("transition from Busy to Idle when timeout delay")

        assertThat(lines).containsSequence(
            "redefine contains trigger: TimeoutTrigger {",
            "redefine refers timeout: Timeout = _delay",
            "}",
        )
    }

    @Test
    fun `a guard contains its expression`() {
        val lines = statechartLines("transition from Idle to Busy [ count < 3 ]")

        assertThat(lines).containsSequence(
            "redefine contains guard: Guard {",
            "redefine contains expression: LessThanOperatorExpression {",
            "redefine contains left: VariableExpression {",
            "redefine refers variable: Variable = _count",
            "}",
            "redefine contains right: LiteralIntegerExpression {",
            "redefine refers value: int = 3",
            "}",
            "}",
            "}",
        )
    }

    @Test
    fun `a raise event action refers to the port and the event of its interface`() {
        val lines = statechartLines("transition from Idle to Busy / raise control.done;")

        assertThat(lines).containsSequence(
            "contains raise_control_done: RaiseEventAction subsets actions {",
            "redefine refers port: Port = _control",
            "redefine refers declaration: EventDeclaration = _test::declaration__Control__done",
            "}",
        )
    }

    @Test
    fun `each setting of a timeout refers to it and holds the value it sets`() {
        val lines = statechartLines("transition from Idle to Busy / set delay := 2 s; set delay := 5 s;")

        assertThat(lines).contains("contains _delay: Timeout subsets timeouts")
        assertThat(lines).containsSequence(
            "contains set_delay: SetTimeoutAction subsets actions {",
            "redefine refers timeout: Timeout = _delay",
            "redefine refers value: int = 2",
            "}",
            "contains set_delay_2: SetTimeoutAction subsets actions {",
            "redefine refers timeout: Timeout = _delay",
            "redefine refers value: int = 5",
            "}",
        )
    }

    @Test
    fun `an assignment action refers to the variable and contains its value`() {
        val lines = statechartLines("transition from Idle to Busy / flag := true;")

        assertThat(lines).containsSequence(
            "contains assign_flag: AssignmentAction subsets actions {",
            "redefine refers variable: Variable = _flag",
            "redefine contains expression: LiteralBooleanExpression {",
            "redefine refers value: bool = true",
            "}",
            "}",
        )
    }

    @Test
    fun `arithmetic operators contain their operands`() {
        val lines = statechartLines("transition from Idle to Busy / count := count + 1 - 2 * 3 / 4;")

        assertThat(lines).containsSequence(
            "redefine contains expression: MinusOperatorExpression {",
            "redefine contains left: PlusOperatorExpression {",
            "redefine contains left: VariableExpression {",
            "redefine refers variable: Variable = _count",
            "}",
            "redefine contains right: LiteralIntegerExpression {",
            "redefine refers value: int = 1",
            "}",
            "}",
            "redefine contains right: DivideOperatorExpression {",
            "redefine contains left: MultiplyOperatorExpression {",
            "redefine contains left: LiteralIntegerExpression {",
            "redefine refers value: int = 2",
            "}",
            "redefine contains right: LiteralIntegerExpression {",
            "redefine refers value: int = 3",
            "}",
            "}",
            "redefine contains right: LiteralIntegerExpression {",
            "redefine refers value: int = 4",
            "}",
            "}",
            "}",
        )
    }

    @Test
    fun `unary operators contain their body`() {
        val lines = statechartLines("transition from Idle to Busy / count := - + count;")

        assertThat(lines).containsSequence(
            "redefine contains expression: UnaryMinusExpression {",
            "redefine contains body: UnaryPlusExpression {",
            "redefine contains body: VariableExpression {",
            "redefine refers variable: Variable = _count",
            "}",
            "}",
            "}",
        )
    }

    @Test
    fun `boolean operators and negation contain their operands`() {
        val lines = statechartLines("transition from Idle to Busy / flag := flag and not flag or false;")

        assertThat(lines).containsSequence(
            "redefine contains expression: OrOperatorExpression {",
            "redefine contains left: AndOperatorExpression {",
            "redefine contains left: VariableExpression {",
            "redefine refers variable: Variable = _flag",
            "}",
            "redefine contains right: UnaryNotExpression {",
            "redefine contains body: VariableExpression {",
            "redefine refers variable: Variable = _flag",
            "}",
            "}",
            "}",
            "redefine contains right: LiteralBooleanExpression {",
            "redefine refers value: bool = false",
            "}",
            "}",
        )
    }

    @Test
    fun `comparison operators contain their operands`() {
        val lines = statechartLines(
            """
                transition from Idle to Busy / flag := count < 1; flag := count <= 1; flag := count > 1;
                    flag := count >= 1; flag := count == 1; flag := count != 1;
            """.trimIndent(),
        )

        val expressions = lines.filter {
            it.startsWith("redefine contains expression:")
        }

        assertThat(expressions).containsExactly(
            "redefine contains expression: LessThanOperatorExpression {",
            "redefine contains expression: LessThanOrEqualsOperatorExpression {",
            "redefine contains expression: GreaterThanOperatorExpression {",
            "redefine contains expression: GreaterThanOrEqualsOperatorExpression {",
            "redefine contains expression: EqualityOperatorExpression {",
            "redefine contains expression: InequalityOperatorExpression {",
        )
    }

    @Test
    fun `a sync component contains its component instances`() {
        val lines = systemLines(system)

        assertThat(lines).containsSequence(
            "contains _leader: _test::_Leader subsets components",
            "contains _worker: _test::_Worker subsets components",
        )
    }

    @Test
    fun `a sync component contains its unbound ports and refers to the instance port of each bound one`() {
        val lines = systemLines(system)

        assertThat(lines).containsSequence(
            "class _System : SyncComponent {",
            "contains _spare: ProvidedPort subsets ports {",
            "redefine contains interface: _test::_Control",
            "}",
            "refers _control: Port subsets ports = _leader._control",
        )
    }

    @Test
    fun `a channel connects the provided port to the required port`() {
        val lines = systemLines(system)

        assertThat(lines).containsSequence(
            "contains channel_leader_workerControl_to_worker_control: Channel subsets channels {",
            "redefine refers inputPort: Port = _leader._workerControl",
            "redefine refers outputPort: Port = _worker._control",
            "}",
        )
    }

    @Test
    fun `an EF verification case redefines the component and contains an Eventually property`() {
        val lines = systemLines(
            system,
            """
                verification case LeaderIdleReachable of System {
                    EF state leader.Main.Idle
                }
            """.trimIndent(),
        )

        assertThat(lines).containsSequence(
            "@VerificationCase",
            "class _LeaderIdleReachable : GammaVerificationCase {",
            "redefine contains component: _test::_System",
            "redefine refers timeUnitMilliseconds: int = 1",
            "redefine contains propertyExpression: Eventually {",
            "redefine contains body: IsStateActiveExpression {",
            "redefine refers state: State = component._leader._Main._Idle",
            "}",
            "}",
            "}",
        )
    }

    @Test
    fun `an AG verification case contains a MustAlways property over a variable of an instance`() {
        val lines = systemLines(
            system,
            """
                verification case LeaderCountStaysSmall of System {
                    AG variable leader.count < 2
                }
            """.trimIndent(),
        )

        assertThat(lines).containsSequence(
            "redefine contains propertyExpression: MustAlways {",
            "redefine contains body: LessThanOperatorExpression {",
            "redefine contains left: VariableExpression {",
            "redefine refers variable: Variable = component._leader._count",
            "}",
        )
    }

    private fun constrainedLines(): List<String> {
        return oxstsLines(model("SchedulingConstraints.gamma"))
    }

    @Test
    fun `a scheduling constraint is contained by the component that declares it, in the model's time unit`() {
        val lines = constrainedLines()

        assertThat(lines).containsSequence(
            "contains scheduling: SchedulingConstraint subsets schedulingConstraint {",
            "redefine refers minimumPeriod: int = 1",
            "redefine refers maximumPeriod: int = 2",
            "}",
        )
        val caseLines = lines.dropWhile {
            !it.endsWith(": GammaVerificationCase {")
        }
        assertThat(caseLines).isNotEmpty.noneMatch {
            it.contains("SchedulingConstraint")
        }
    }

    @Test
    fun `a state atom names the state by its containment path in the instance`() {
        val lines = oxstsLines(model("StateAtoms.gamma"))

        assertThat(lines).contains("redefine refers state: State = component._machine._Main._Outer._Inner._Nested")
        assertThat(lines).contains("redefine refers state: State = component._Main._Outer._Inner._Nested")
    }

    @Test
    fun `the actions of a block are serialized in order`() {
        val lines = statechartLines("transition from Idle to Busy when control.start / { count := 1; raise control.done; }")

        assertThat(lines).containsSubsequence(
            "contains assign_count: AssignmentAction subsets actions {",
            "contains raise_control_done: RaiseEventAction subsets actions {",
        )
    }

    private val historyStatechart = model("History.gamma")

    @Test
    fun `a shallow history node is contained in its region and its transition in the statechart`() {
        val lines = oxstsLines(historyStatechart)

        assertThat(lines).contains("contains _History: ShallowHistory subsets shallowHistory")
        assertThat(lines).containsSequence(
            "contains transition_History_to_Second: Transition subsets transitions {",
            "redefine refers from: StateNode = _Main._Working._Progress._History",
            "redefine refers to: StateNode = _Main._Working._Progress._Second",
            "redefine refers priority: int = 0",
            "}",
        )
    }

    @Test
    fun `a transition to a history node refers to the node by its path`() {
        val lines = oxstsLines(historyStatechart)

        assertThat(lines).containsSequence(
            "contains transition_Paused_to_History: Transition subsets transitions {",
            "redefine refers from: StateNode = _Main._Paused",
            "redefine refers to: StateNode = _Main._Working._Progress._History",
        )
    }

    private val cascadeSystem = model("Cascades.gamma")

    @Test
    fun `a cascade composite contains one execution step per entry of its execution list in order`() {
        val lines = oxstsLines(cascadeSystem)

        assertThat(lines).containsSequence(
            "class _Repeated : CascadeComponent {",
            "refers _control: Port subsets ports = _first._control",
            "contains _first: _test::_Worker subsets components",
            "contains _second: _test::_Worker subsets components",
            "contains execute_0: ExecutionStep subsets executionSteps {",
            "redefine refers component: Component = _first",
            "}",
            "contains execute_1: ExecutionStep subsets executionSteps {",
            "redefine refers component: Component = _second",
            "}",
            "contains execute_2: ExecutionStep subsets executionSteps {",
            "redefine refers component: Component = _first",
            "}",
        )
    }

    @Test
    fun `a cascade composite without an execution list contains no execution step`() {
        val lines = oxstsLines(cascadeSystem)

        assertThat(lines).containsSequence(
            "class _Declared : CascadeComponent {",
            "contains _first: _test::_Worker subsets components",
            "contains _second: _test::_Worker subsets components",
            "}",
        )
    }

    private val parameterStatechart = model("Parameters.gamma")

    @Test
    fun `an event contains one parameter per declared parameter of its type, each with its position and a global declaration of its own`() {
        val lines = oxstsLines(parameterStatechart)

        assertThat(lines).containsSequence(
            "global containment declaration__Measurements__sample: EventDeclaration",
            "global containment declaration__Measurements__sample__value: ParameterDeclaration",
            "global containment declaration__Measurements__sample__valid: ParameterDeclaration",
        )
        assertThat(lines).containsSequence(
            "contains _sample: Event subsets events {",
            "redefine refers declaration: EventDeclaration = _test::declaration__Measurements__sample",
            "redefine refers direction: EventDirection = EventDirection::In",
            "redefine refers index: int = 0",
            "contains _value: IntegerParameter subsets parameters {",
            "redefine refers declaration: ParameterDeclaration = _test::declaration__Measurements__sample__value",
            "redefine refers index: int = 0",
            "}",
            "contains _valid: BooleanParameter subsets parameters {",
            "redefine refers declaration: ParameterDeclaration = _test::declaration__Measurements__sample__valid",
            "redefine refers index: int = 1",
            "}",
            "}",
        )
        assertThat(lines).containsSubsequence(
            "contains _moved: Event subsets events {",
            "redefine refers declaration: EventDeclaration = _test::declaration__Measurements__moved",
            "redefine refers direction: EventDirection = EventDirection::In",
            "contains _position: _test::parameter_Point subsets parameters {",
        )
    }

    @Test
    fun `a persistent event redefines its persistency`() {
        val lines = oxstsLines(parameterStatechart)

        assertThat(lines).containsSubsequence(
            "contains _level: Event subsets events {",
            "redefine refers declaration: EventDeclaration = _test::declaration__Measurements__level",
            "redefine refers direction: EventDirection = EventDirection::In",
            "redefine refers persistent: bool = true",
            "contains _value: IntegerParameter subsets parameters {",
        )
    }

    @Test
    fun `a parameter reference refers to the parameter of the received event`() {
        val lines = oxstsLines(parameterStatechart)

        assertThat(lines).containsSequence(
            "redefine contains guard: Guard {",
            "redefine contains expression: ParameterExpression {",
            "redefine refers port: Port = _measure",
            "redefine refers declaration: ParameterDeclaration = _test::declaration__Measurements__sample__valid",
            "}",
            "}",
        )
        assertThat(lines).containsSequence(
            "contains assign_kept: AssignmentAction subsets actions {",
            "redefine refers variable: Variable = _kept",
            "redefine contains expression: ParameterExpression {",
            "redefine refers port: Port = _measure",
            "redefine refers declaration: ParameterDeclaration = _test::declaration__Measurements__sample__value",
            "}",
            "}",
        )
    }

    @Test
    fun `a raise with arguments contains one argument per parameter of the raised event`() {
        val lines = oxstsLines(parameterStatechart)

        assertThat(lines).containsSequence(
            "contains raise_measure_reading: RaiseEventAction subsets actions {",
            "redefine refers port: Port = _measure",
            "redefine refers declaration: EventDeclaration = _test::declaration__Measurements__reading",
            "contains argument_value: Argument subsets arguments {",
            "redefine refers declaration: ParameterDeclaration = _test::declaration__Measurements__reading__value",
            "redefine contains expression: PlusOperatorExpression {",
        )
    }

    private val recordStatechart = model("Records.gamma")

    @Test
    fun `a record type is an OXSTS record with field defaults`() {
        val lines = oxstsLines(recordStatechart)

        assertThat(lines).containsSequence(
            "record _Point {",
            "var _x: int := 0",
            "var _y: int := 0",
            "}",
        )
        assertThat(lines).containsSequence(
            "record _Box {",
            "var _corner: _test::_Point := _test::_Point { _x = 0 }",
            "var _open: bool := false",
            "}",
        )
    }

    @Test
    fun `a record type has a value class holding the record and a parameter class holding its queued ones`() {
        val lines = oxstsLines(recordStatechart)

        assertThat(lines).containsSequence(
            "class value_Point : ArgumentValue {",
            "var value: _test::_Point := _test::_Point { _x = 0 }",
            "",
            "redefine prop evaluate(): _test::_Point {",
            "return value",
            "}",
            "",
            "redefine tran set(value: _test::_Point) {",
            "self.value := value",
            "}",
            "",
            "redefine tran reset() {",
            "value := _test::_Point { _x = 0 }",
            "}",
            "",
            "redefine tran havoc() {",
            "havoc(value)",
            "}",
            "}",
        )
        assertThat(lines).containsSequence(
            "class parameter_Point : Parameter {",
            "redefine contains received: _test::value_Point",
            "redefine contains raised: _test::value_Point",
            "",
            "var queued: _test::_Point[slots] := [_test::_Point { _x = 0 }, ...]",
            "",
            "redefine prop head(): _test::_Point {",
            "return queued[0]",
            "}",
            "",
            "redefine tran store(slot: int, value: _test::_Point) {",
            "queued[slot] := value",
            "}",
            "",
            "redefine tran storeArbitrary(slot: int) {",
            "var value: _test::_Point := _test::_Point { _x = 0 }",
            "havoc(value)",
            "queued[slot] := value",
            "}",
            "",
            "redefine tran shift() {",
            "inline for (slot in 0..<slots - 1) {",
            "queued[slot] := queued[slot + 1]",
            "}",
            "queued[slots - 1] := _test::_Point { _x = 0 }",
            "}",
            "",
            "redefine tran clear() {",
            "inline for (slot in 0..<slots) {",
            "queued[slot] := _test::_Point { _x = 0 }",
            "}",
            "}",
            "}",
        )
    }

    @Test
    fun `a record type has a variable class whose initializer and restore read one default binding per leaf field`() {
        val lines = oxstsLines(recordStatechart)

        assertThat(lines).containsSequence(
            "class variable_Box : Variable {",
            "refers default_corner_x: int = 0",
            "refers default_corner_y: int = 0",
            "refers default_open: bool = false",
            "",
            "var variable: _test::_Box := _test::_Box { _corner = _test::_Point { _x = default_corner_x, _y = default_corner_y }, _open = default_open }",
            "",
            "redefine prop evaluate(): _test::_Box {",
            "return variable",
            "}",
            "",
            "redefine tran set(value: _test::_Box) {",
            "variable := value",
            "}",
            "",
            "redefine tran restore() {",
            "variable := _test::_Box { _corner = _test::_Point { _x = default_corner_x, _y = default_corner_y }, _open = default_open }",
            "}",
            "}",
        )
    }

    @Test
    fun `a record type has one access class per field that reads and updates the field`() {
        val lines = oxstsLines(recordStatechart)

        assertThat(lines).containsSequence(
            "class access_Point_x : FieldAccessExpression {",
            "redefine prop evaluate(): any {",
            "return (operand.evaluate() as _test::_Point)._x",
            "}",
            "",
            "redefine prop updated(original: any, value: any): any {",
            "return _test::_Point { _x = value as int, _y = (original as _test::_Point)._y }",
            "}",
            "}",
        )
        assertThat(lines).containsSequence(
            "class access_Box_corner : FieldAccessExpression {",
            "redefine prop evaluate(): any {",
            "return (operand.evaluate() as _test::_Box)._corner",
            "}",
            "",
            "redefine prop updated(original: any, value: any): any {",
            "return _test::_Box { _corner = value as _test::_Point, _open = (original as _test::_Box)._open }",
            "}",
            "}",
        )
    }

    @Test
    fun `a record variable redefines the default bindings of its initial value`() {
        val lines = oxstsLines(recordStatechart)

        assertThat(lines).containsSequence(
            "contains _position: _test::variable_Point subsets variables {",
            "redefine refers default_x: int = 3",
            "}",
            "contains _copy: _test::variable_Point subsets variables {",
            "}",
            "contains _box: _test::variable_Box subsets variables {",
            "redefine refers default_corner_y: int = -2",
            "redefine refers default_open: bool = true",
            "}",
        )
    }

    @Test
    fun `a nested field read chains the access classes through their operands`() {
        val lines = oxstsLines(recordStatechart)

        assertThat(lines).containsSequence(
            "redefine contains expression: GreaterThanOperatorExpression {",
            "redefine contains left: _test::access_Point_x {",
            "redefine contains operand: _test::access_Box_corner {",
            "redefine contains operand: VariableExpression {",
            "redefine refers variable: Variable = _box",
            "}",
            "}",
            "}",
        )
    }

    @Test
    fun `a nested field write assigns the variable the record updated outermost field first`() {
        val lines = oxstsLines(recordStatechart)

        assertThat(lines).containsSequence(
            "contains assign_box: AssignmentAction subsets actions {",
            "redefine refers variable: Variable = _box",
            "redefine contains expression: FieldUpdateExpression {",
            "redefine contains field: _test::access_Box_corner {",
            "redefine contains operand: VariableExpression {",
            "redefine refers variable: Variable = _box",
            "}",
            "}",
            "redefine contains value: FieldUpdateExpression {",
            "redefine contains field: _test::access_Point_x {",
            "redefine contains operand: _test::access_Box_corner {",
            "redefine contains operand: VariableExpression {",
            "redefine refers variable: Variable = _box",
            "}",
            "}",
            "}",
            "redefine contains value: LiteralIntegerExpression {",
            "redefine refers value: int = 5",
            "}",
            "}",
            "}",
            "}",
        )
    }

    @Test
    fun `a whole record assignment assigns the variable the other record`() {
        val lines = oxstsLines(recordStatechart)

        assertThat(lines).containsSequence(
            "contains assign_copy: AssignmentAction subsets actions {",
            "redefine refers variable: Variable = _copy",
            "redefine contains expression: VariableExpression {",
            "redefine refers variable: Variable = _position",
            "}",
            "}",
        )
    }

    @Test
    fun `an interface with one parent extends the parent's class, its events after the parent's`() {
        val lines = oxstsLines(
            """
                package test
                interface Greeting {
                    in event hello
                }
                interface Reply extends Greeting {
                    out event welcome
                }
            """.trimIndent(),
        )

        assertThat(lines).containsSequence(
            "class _Reply : _test::_Greeting {",
            "contains _welcome: Event subsets events {",
            "redefine refers declaration: EventDeclaration = _test::declaration__Reply__welcome",
            "redefine refers direction: EventDirection = EventDirection::Out",
            "redefine refers index: int = 1",
            "}",
            "}",
        )
    }

    @Test
    fun `an interface with several parents contains every ancestor's events before its own, bound to the ancestor's declarations`() {
        val lines = oxstsLines(
            """
                package test
                interface Greeting {
                    in event hello
                }
                interface Farewell {
                    in event bye
                }
                interface Conversation extends Greeting, Farewell {
                    out event welcome
                }
            """.trimIndent(),
        )

        assertThat(lines).containsSubsequence(
            "class _Conversation : Interface {",
            "contains _hello: Event subsets events {",
            "redefine refers declaration: EventDeclaration = _test::declaration__Greeting__hello",
            "redefine refers direction: EventDirection = EventDirection::In",
            "contains _bye: Event subsets events {",
            "redefine refers declaration: EventDeclaration = _test::declaration__Farewell__bye",
            "redefine refers direction: EventDirection = EventDirection::In",
            "contains _welcome: Event subsets events {",
            "redefine refers declaration: EventDeclaration = _test::declaration__Conversation__welcome",
            "redefine refers direction: EventDirection = EventDirection::Out",
        )
    }

    private val inoutStatechart = model("InoutEvents.gamma")

    @Test
    fun `an inout event is one event with its direction`() {
        val lines = oxstsLines(inoutStatechart)

        assertThat(lines).containsSequence(
            "class _Duplex : Interface {",
            "contains _ping: Event subsets events {",
            "redefine refers declaration: EventDeclaration = _test::declaration__Duplex__ping",
            "redefine refers direction: EventDirection = EventDirection::InOut",
            "redefine refers index: int = 0",
            "}",
            "}",
        )
    }

    @Test
    fun `a raise atom on a bound port of a composite names the port of the composite`() {
        val lines = oxstsLines(model("BoundPortRaise.gamma"))

        assertThat(lines).containsSequence(
            "redefine contains body: IsEventRaisedExpression {",
            "redefine refers port: Port = component._output",
            "redefine refers declaration: EventDeclaration = _test::declaration__Control__done",
            "}",
        )
    }

    @Test
    fun `a port shadowed by a state of the same name is reached through the statechart`() {
        val lines = oxstsLines(model("ShadowedPort.gamma"))

        assertThat(lines).containsSequence(
            "redefine contains trigger: TimeoutTrigger {",
            "redefine refers timeout: Timeout = (statechart as _test::_Monitor)._Busy",
            "}",
            "contains raise_Error_error: RaiseEventAction subsets actions {",
            "redefine refers port: Port = (statechart as _test::_Monitor)._Error",
            "redefine refers declaration: EventDeclaration = _test::declaration__Alarm__error",
            "}",
        )
    }

    @Test
    fun `a raise atom reads whether the event is raised on the port of the instance`() {
        val lines = oxstsLines(
            """
                package test
                interface Control {
                    out event done
                }
                statechart Machine [
                    port control : provides Control
                ] {
                }
                sync System {
                    component machine : Machine
                }
                verification case Raised of System {
                    EF raise machine.control.done
                }
            """.trimIndent(),
        )

        assertThat(lines).containsSequence(
            "redefine contains propertyExpression: Eventually {",
            "redefine contains body: IsEventRaisedExpression {",
            "redefine refers port: Port = component._machine._control",
            "redefine refers declaration: EventDeclaration = _test::declaration__Control__done",
            "}",
            "}",
        )
    }

    private fun asynchronousLines(): List<String> {
        return oxstsLines(model("Asynchronous.gamma"))
    }

    @Test
    fun `a queue holds its event passings as written with their positions`() {
        val lines = asynchronousLines()

        assertThat(lines).containsSequence(
            "contains _high: MessageQueue subsets queues {",
            "redefine refers position: int = 1",
            "redefine refers priority: int = 2",
            "redefine refers capacity: int = 1",
            "redefine refers discardStrategy: DiscardStrategy = DiscardStrategy::Incoming",
            "contains passing_0: EventPassing subsets passings {",
            "redefine refers position: int = 0",
            "redefine contains source: AnyPortEventReference {",
            "redefine refers port: Port = _signals",
            "}",
            "}",
            "}",
        )
    }

    @Test
    fun `an event passing holds its source and its target as written`() {
        val lines = oxstsLines(
            """
                package test
                interface Signals {
                    in event first
                    in event second
                }
                statechart Receiver [
                    port signals : provides Signals
                ] {
                }
                adapter Buffered of component receiver : Receiver {
                    clock ticker (rate = 1 s)
                    when any / run
                    queue messages (priority = 1, capacity = 1, discard = oldest) {
                        signals.first -> signals.second, ticker
                    }
                }
            """.trimIndent(),
        )

        assertThat(lines).containsSequence(
            "redefine refers discardStrategy: DiscardStrategy = DiscardStrategy::Oldest",
            "contains passing_0: EventPassing subsets passings {",
            "redefine refers position: int = 0",
            "redefine contains source: PortEventReference {",
            "redefine refers port: Port = _signals",
            "redefine refers declaration: EventDeclaration = _test::declaration__Signals__first",
            "}",
            "redefine contains target: PortEventReference {",
            "redefine refers port: Port = _signals",
            "redefine refers declaration: EventDeclaration = _test::declaration__Signals__second",
            "}",
            "}",
            "contains passing_1: EventPassing subsets passings {",
            "redefine refers position: int = 1",
            "redefine contains source: ClockTickReference {",
            "redefine refers clock: Clock = _ticker",
            "}",
            "}",
        )
        assertThat(lines).containsSequence(
            "redefine contains trigger: AnyTrigger",
            "redefine refers controlFunction: ControlFunction = ControlFunction::RunOnce",
        )
    }

    @Test
    fun `an adapter holds its control specifications as written`() {
        val lines = oxstsLines(model("ResetMessages.gamma"))

        assertThat(lines).containsSequence(
            "contains control_1: ControlSpecification subsets controlSpecifications {",
            "redefine contains trigger: MessageTrigger {",
            "redefine contains reference: PortEventReference {",
            "redefine refers port: Port = _signals",
            "redefine refers declaration: EventDeclaration = _test::declaration__Signals__second",
            "}",
            "}",
            "redefine refers controlFunction: ControlFunction = ControlFunction::Reset",
            "}",
        )
    }

    @Test
    fun `a composite holds its instances, channels and execution list as written`() {
        val lines = asynchronousLines()

        assertThat(lines).containsSubsequence(
            "contains _sender: _test::adapter_Sender subsets adapters",
            "contains _buffered: _test::_Buffered subsets adapters",
            "contains channel_sender_replies_to_buffered_replies: Channel subsets channels {",
            "redefine refers inputPort: Port = _sender.wrapped._replies",
            "redefine refers outputPort: Port = _buffered._replies",
            "contains execute_0: AsynchronousExecutionStep subsets executionSteps {",
            "redefine refers adapter: AsynchronousAdapter = _sender",
        )
    }

    @Test
    fun `an asynchronous statechart specializes the library's default adapter with its capacity, if it writes one`() {
        val lines = oxstsLines(
            """
                package test
                @Asynchronous
                statechart Plain {
                }
                @Asynchronous
                statechart Sized capacity (2) {
                }
            """.trimIndent(),
        )

        assertThat(lines).containsSequence(
            "class adapter_Plain : DefaultAdapter {",
            "redefine contains wrapped: _test::_Plain",
            "}",
        )
        assertThat(lines).containsSequence(
            "class adapter_Sized : DefaultAdapter {",
            "redefine contains wrapped: _test::_Sized",
            "redefine refers queueCapacity: int = 2",
            "}",
        )
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("unmappedConstructs")
    fun `a construct the serializer does not map yet is a located diagnostic`(construct: String, source: String) {
        val resourceSet = resourceSetProvider.get()
        parseHelper.parse("package other", URI.createURI("other.gamma"), resourceSet)
        val gammaPackage = parseHelper.parse(source.trimIndent(), URI.createURI("test.gamma"), resourceSet)
        EcoreUtil.resolveAll(gammaPackage)
        assertThat(gammaPackage.eResource().errors).isEmpty()

        assertThatThrownBy {
            GammaToOxstsSerializer(GammaNameMap(), GammaCompiler.timeUnitMilliseconds(gammaPackage)).transformToOxsts(gammaPackage)
        }.isInstanceOf(UnmappedGammaConstructException::class.java).hasMessageContaining(construct).hasMessageContaining("is not mapped to the Semantifyr Language yet").hasMessageMatching("(?s).*:\\d+: .*")
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("refusedConstructs")
    fun `a construct the user decided to refuse is a located diagnostic`(construct: String, source: String) {
        val gammaPackage = parseHelper.parse(source.trimIndent(), URI.createURI("test.gamma"), resourceSetProvider.get())
        EcoreUtil.resolveAll(gammaPackage)
        assertThat(gammaPackage.eResource().errors).isEmpty()

        assertThatThrownBy {
            GammaToOxstsSerializer(GammaNameMap(), GammaCompiler.timeUnitMilliseconds(gammaPackage)).transformToOxsts(gammaPackage)
        }.isInstanceOf(UnmappedGammaConstructException::class.java).hasMessageContaining("$construct is refused").hasMessageMatching("(?s)test.gamma:\\d+: .*")
    }

    companion object {
        private fun model(name: String): String {
            return checkNotNull(javaClass.getResource("GammaToOxstsSerializerTest/$name")).readText()
        }

        @JvmStatic
        fun unmappedConstructs(): Stream<Arguments> {
            return Stream.of(
                Arguments.of(
                    "a transition to the history node 'History' of a top-level region",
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
                                shallow history History
                                state Idle
                            }
                            transition from MainInitial to Idle
                            transition from Idle to History when control.start
                        }
                    """.trimIndent(),
                ),
                Arguments.of(
                    "an initial transition with a trigger or guard",
                    """
                        package test
                        statechart Machine {
                            var count : integer
                            region Main {
                                initial MainInitial
                                state Idle
                            }
                            transition from MainInitial to Idle [count = 0]
                        }
                    """.trimIndent(),
                ),
                Arguments.of(
                    "an anonymous record type",
                    """
                        package test
                        type Box : record {
                            corner : record {
                                x : integer
                            }
                        }
                    """.trimIndent(),
                ),
                Arguments.of(
                    "a record literal outside a variable's initial value",
                    """
                        package test
                        type Point : record {
                            x : integer
                        }
                        statechart Machine {
                            var position : Point
                            timeout delay
                            region Main {
                                initial MainInitial
                                state Idle
                            }
                            transition from MainInitial to Idle
                            transition from Idle to Idle when timeout delay / position := #Point { x := 1 };
                        }
                    """.trimIndent(),
                ),
                Arguments.of(
                    "the asynchronous composite 'Inner' inside the asynchronous composite 'Outer'",
                    model("NestedAsynchronousComposite.gamma"),
                ),
                Arguments.of(
                    "the value of timeout 'delay' other than a constant",
                    """
                        package test
                        statechart Machine {
                            var limit : integer := 1000
                            timeout delay
                            region Main {
                                initial MainInitial
                                state Idle {
                                    entry / set delay := limit ms;
                                }
                            }
                            transition from MainInitial to Idle
                        }
                    """.trimIndent(),
                ),
                Arguments.of(
                    "the queue 'messages' of 'Ticking' storing messages of the environment and clock ticks",
                    model("EnvironmentAndClockQueue.gamma"),
                ),
            )
        }

        @JvmStatic
        fun refusedConstructs(): Stream<Arguments> {
            return Stream.of(
                Arguments.of(
                    "the full-step control function",
                    """
                        package test
                        interface Signals {
                            in event first
                        }
                        statechart Receiver [
                            port signals : provides Signals
                        ] {
                        }
                        adapter Buffered of component receiver : Receiver {
                            when any / full-step
                            queue messages (priority = 1, capacity = 1) {
                                signals.any
                            }
                        }
                    """.trimIndent(),
                ),
                Arguments.of(
                    "a transition from 'Right' to the history node 'History' from an orthogonal region of its parent state",
                    model("HistoryFromOrthogonalRegion.gamma"),
                ),
                Arguments.of(
                    "a channel from the instance 'machine' to itself",
                    """
                        package test
                        interface Control {
                            in event start
                        }
                        statechart Machine [
                            port input : provides Control,
                            port output : requires Control
                        ] {
                        }
                        sync System {
                            component machine : Machine
                            channel [ machine.input ] -o)- [ machine.output ]
                        }
                    """.trimIndent(),
                ),
            )
        }
    }
}
