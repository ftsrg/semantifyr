/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import com.google.inject.Provider
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.InliningTestBase
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.utils.serializeFormatted
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.util.EcoreUtil
import org.eclipse.xtext.resource.XtextResourceSet
import org.eclipse.xtext.testing.util.ParseHelper
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertDoesNotThrow
import org.junit.jupiter.api.assertThrows
import java.math.BigInteger

class PatternStageTest : InliningTestBase() {

    @Inject
    private lateinit var modelParseHelper: ParseHelper<OxstsModelPackage>

    @Inject
    private lateinit var resourceSetProvider: Provider<XtextResourceSet>

    @Test
    fun `a helper pattern matches every transition step`() {
        val junction = parse(testModel(javaClass, "junction.semantifyr"), "junction.semantifyr").single()

        val steps = matchesOf(junction.classNamed("Case"), junction.patternNamed("step"))

        assertThat(steps).containsExactlyInAnyOrder(
            "(root.light.red, root.light.green)",
            "(root.light.green, root.light.red)",
        )
    }

    @Test
    fun `a negated transitive closure refuses the state no step reaches`() {
        val source = testModel(javaClass, "junction.semantifyr")
        val junction = parse(source, "junction.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            runStage(junction.classNamed("Case"))
        }

        assertThat(refusalsOf(exception)).containsExactly(Refusal("junction.semantifyr:${lineOf(source, "contains blink")}", "unreachableState", "(root.light.blink)"))
    }

    @Test
    fun `an instance a library declaration creates is located on the nearest declaration of the case's package`() {
        val model = """
            package test::model

            import test::library

            class Case {
                contains chain: Chain
            }
        """.trimIndent()
        val case = parse(LIBRARY, "library.semantifyr", model, "model.semantifyr").last()

        val exception = assertThrows<PatternViolationException> {
            runStage(case.classNamed("Case"))
        }

        assertThat(refusalsOf(exception)).containsExactly(Refusal("model.semantifyr:${lineOf(model, "contains chain")}", "nodeWithoutNext", "(root.chain.head)"))
    }

    @Test
    fun `an error predicate on the value a binding gives finds the queue that cannot hold a message`() {
        val source = testModel(javaClass, "queues.semantifyr")
        val queues = parse(source, "queues.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            runStage(queues.classNamed("Case"))
        }

        assertThat(refusalsOf(exception)).containsExactlyInAnyOrder(
            Refusal("queues.semantifyr:${lineOf(source, "contains broken")}", "nonPositiveCapacity", "(root.broken)"),
            Refusal("queues.semantifyr:${lineOf(source, "contains small")}", "overfullQueue", "(root.small)"),
        )
    }

    @Test
    fun `the greatest enabled priority selects the highest-priority transitions`() {
        val priorities = parse(testModel(javaClass, "priorities.semantifyr"), "priorities.semantifyr").single()

        val highest = matchesOf(priorities.classNamed("Case"), priorities.patternNamed("highestPriority"))
        val ambiguous = matchesOf(priorities.classNamed("Case"), priorities.patternNamed("ambiguousPriority"))

        assertThat(highest).containsExactlyInAnyOrder(
            "(root.decided, root.decided.high)",
            "(root.tied, root.tied.left)",
            "(root.tied, root.tied.right)",
        )
        assertThat(ambiguous).containsExactly("(root.tied)")
    }

    @Test
    fun `aggregations over no match give no least or greatest value and a count and sum of zero`() {
        val model = """
            package test::aggregations

            class Transition {
                refers priority: int = 1
            }

            class State {
                contains outgoing: Transition[0..*]
            }

            pred leastIsOne(state: State) {
                State(state)
                min { outgoing(state, transition) -> priority(transition) } == 1
            }

            pred hasGreatest(state: State) {
                State(state)
                max { outgoing(state, transition) -> priority(transition) } > -100
            }

            pred countsNone(state: State) {
                State(state)
                count { outgoing(state, _) } == 0
            }

            pred sumsTo(state: State, total: int) {
                State(state)
                total == sum { outgoing(state, transition) -> priority(transition) }
            }

            class Case {
                contains idle: State
                contains busy: State {
                    contains low: Transition subsets outgoing
                    contains high: Transition subsets outgoing {
                        redefine refers priority: int = 3
                    }
                }
            }
        """.trimIndent()
        val aggregations = parse(model, "aggregations.semantifyr").single()
        val case = aggregations.classNamed("Case")

        assertThat(matchesOf(case, aggregations.patternNamed("leastIsOne"))).containsExactly("(root.busy)")
        assertThat(matchesOf(case, aggregations.patternNamed("hasGreatest"))).containsExactly("(root.busy)")
        assertThat(matchesOf(case, aggregations.patternNamed("countsNone"))).containsExactly("(root.idle)")
        assertThat(matchesOf(case, aggregations.patternNamed("sumsTo"))).containsExactlyInAnyOrder(
            "(root.idle, 0)",
            "(root.busy, 4)",
        )
    }

    @Test
    fun `enumeration, string and bool values compare by equality`() {
        val model = """
            package test::values

            enum Color {
                Red,
                Green,
            }

            class Lamp {
                refers color: Color = Color::Red
                refers label: string = "x"
                refers on: bool = true
            }

            pred green(lamp: Lamp) {
                color(lamp) == Color::Green
            }

            pred relabelled(lamp: Lamp) {
                label(lamp) != "x"
            }

            pred off(lamp: Lamp) {
                on(lamp) == false
            }

            class Case {
                contains plain: Lamp
                contains changed: Lamp {
                    redefine refers color: Color = Color::Green
                    redefine refers label: string = "y"
                    redefine refers on: bool = false
                }
            }
        """.trimIndent()
        val values = parse(model, "values.semantifyr").single()
        val case = values.classNamed("Case")

        assertThat(matchesOf(case, values.patternNamed("green"))).containsExactly("(root.changed)")
        assertThat(matchesOf(case, values.patternNamed("relabelled"))).containsExactly("(root.changed)")
        assertThat(matchesOf(case, values.patternNamed("off"))).containsExactly("(root.changed)")
    }

    @Test
    fun `a global feature is a relation of its instances and a global value a function of nothing`() {
        val model = """
            package test::globals

            class Queue {
                refers capacity: int = 2
            }

            global containment spare: Queue {
                redefine refers capacity: int = 4
            }

            global reference limit: int = 3

            error pred overLimit(queue: Queue) {
                spare(queue)
                capacity(queue) > limit()
            }

            class Case {
                contains queue: Queue
            }
        """.trimIndent()
        val globals = parse(model, "globals.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            runStage(globals.classNamed("Case"))
        }

        assertThat(refusalsOf(exception)).containsExactly(Refusal("globals.semantifyr:${lineOf(model, "global containment spare")}", "overLimit", "(spare)"))
    }

    @Test
    fun `an error match without an instance is located on the case's class`() {
        val model = """
            package test::limits

            global reference limit: int = 3

            error pred lowLimit() {
                limit() < 5
            }

            class Case
        """.trimIndent()
        val limits = parse(model, "limits.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            runStage(limits.classNamed("Case"))
        }

        assertThat(refusalsOf(exception)).containsExactly(Refusal("limits.semantifyr:${lineOf(model, "class Case")}", "lowLimit", "()"))
    }

    @Test
    fun `an integer beyond 32 bits is computed exactly`() {
        val model = """
            package test::integers

            class Queue {
                refers capacity: int = 2000000000
            }

            pred doubledBeyondCapacity(queue: Queue) {
                capacity(queue) + capacity(queue) > capacity(queue)
            }

            class Case {
                contains queue: Queue
            }
        """.trimIndent()
        val integers = parse(model, "integers.semantifyr").single()

        val matches = matchesOf(integers.classNamed("Case"), integers.patternNamed("doubledBeyondCapacity"))

        assertThat(matches).containsExactly("(root.queue)")
    }

    @Test
    fun `a division by zero is a compile error located on the division`() {
        val model = """
            package test::division

            class Queue {
                refers capacity: int = 0
            }

            error pred spread(queue: Queue) {
                100 / capacity(queue) > 1
            }

            class Case {
                contains queue: Queue
            }
        """.trimIndent()
        val division = parse(model, "division.semantifyr").single()

        val exception = assertThrows<IllegalStateException> {
            runStage(division.classNamed("Case"))
        }

        assertThat(exception.message).startsWith("division.semantifyr:${lineOf(model, "100 / capacity(queue)")}: ")
    }

    @Test
    fun `a division the rest of its block rules out divides nothing`() {
        val model = """
            package test::division

            class Queue {
                refers capacity: int = 0
            }

            error pred spread(queue: Queue) {
                capacity(queue) != 0
                100 / capacity(queue) > 1
            }

            class Case {
                contains queue: Queue
            }
        """.trimIndent()
        val division = parse(model, "division.semantifyr").single()

        assertDoesNotThrow {
            runStage(division.classNamed("Case"))
        }
    }

    @Test
    fun `an absent value matches no term and matches the tests of absence`() {
        val model = """
            package test::absence

            class Port {
                refers capacity: int
            }

            pred small(port: Port) {
                capacity(port) < 1
            }

            pred unset(port: Port) {
                capacity(port) == nothing
            }

            pred unsetRelationally(port: Port) {
                Port(port)
                !capacity(port, _)
            }

            pred set(port: Port) {
                capacity(port) != nothing
            }

            class Case {
                contains open: Port
                contains closed: Port {
                    redefine refers capacity: int = 0
                }
            }
        """.trimIndent()
        val absence = parse(model, "absence.semantifyr").single()
        val case = absence.classNamed("Case")

        assertThat(matchesOf(case, absence.patternNamed("small"))).containsExactly("(root.closed)")
        assertThat(matchesOf(case, absence.patternNamed("unset"))).containsExactly("(root.open)")
        assertThat(matchesOf(case, absence.patternNamed("unsetRelationally"))).containsExactly("(root.open)")
        assertThat(matchesOf(case, absence.patternNamed("set"))).containsExactly("(root.closed)")
    }

    @Test
    fun `an any-typed feature compares with an int and a real by the kind of value it holds`() {
        val model = """
            package test::loose

            class Cell {
                refers content: any = 1
            }

            pred aboveOne(cell: Cell) {
                content(cell) > 1
            }

            pred one(cell: Cell) {
                content(cell) == 1
            }

            pred halfway(cell: Cell) {
                content(cell, value)
                value < 2.5
            }

            class Case {
                contains whole: Cell
                contains fraction: Cell {
                    redefine refers content: any = 1.5
                }
                contains flag: Cell {
                    redefine refers content: any = true
                }
            }
        """.trimIndent()
        val loose = parse(model, "loose.semantifyr").single()
        val case = loose.classNamed("Case")

        assertThat(matchesOf(case, loose.patternNamed("aboveOne"))).containsExactly("(root.fraction)")
        assertThat(matchesOf(case, loose.patternNamed("one"))).containsExactly("(root.whole)")
        assertThat(matchesOf(case, loose.patternNamed("halfway"))).containsExactlyInAnyOrder("(root.whole)", "(root.fraction)")
    }

    @Test
    fun `a negated read of an any-typed feature holds only where the feature holds no value of any kind`() {
        val loose = parse(LOOSE_CELLS, "loose.semantifyr").single()

        assertThat(matchesOf(loose.classNamed("Case"), loose.patternNamed("empty"))).containsExactly("(root.blank)")
    }

    @Test
    fun `the absence tests of an any-typed feature tell a value of any kind from none`() {
        val loose = parse(LOOSE_CELLS, "loose.semantifyr").single()
        val case = loose.classNamed("Case")

        assertThat(matchesOf(case, loose.patternNamed("unset"))).containsExactly("(root.blank)")
        assertThat(matchesOf(case, loose.patternNamed("set"))).containsExactlyInAnyOrder(
            "(root.whole)",
            "(root.fraction)",
            "(root.flag)",
            "(root.label)",
        )
    }

    @Test
    fun `a division by zero inside an aggregation is a compile error located on the division`() {
        val model = """
            package test::division

            class Transition {
                refers weight: int = 0
            }

            class State {
                contains outgoing: Transition
            }

            error pred spread(state: State) {
                State(state)
                sum { outgoing(state, transition) -> 100 / weight(transition) } > 1
            }

            class Case {
                contains state: State
            }
        """.trimIndent()
        val division = parse(model, "division.semantifyr").single()

        val exception = assertThrows<IllegalStateException> {
            runStage(division.classNamed("Case"))
        }

        assertThat(exception.message).startsWith("division.semantifyr:${lineOf(model, "100 / weight(transition)")}: ")
    }

    @Test
    fun `a class-level invariant refuses the instances of the class that match it`() {
        val model = """
            package test::invariant

            class Message

            class Queue {
                refers capacity: int = 1
                contains messages: Message[0..*]

                error pred overfull() {
                    count { messages(self, _) } > capacity(self)
                }
            }

            class Case {
                contains fine: Queue {
                    contains only: Message subsets messages
                }
                contains full: Queue {
                    contains first: Message subsets messages
                    contains second: Message subsets messages
                }
            }
        """.trimIndent()
        val invariant = parse(model, "invariant.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            runStage(invariant.classNamed("Case"))
        }

        assertThat(refusalsOf(exception)).containsExactly(Refusal("invariant.semantifyr:${lineOf(model, "contains full")}", "overfull", "(root.full)"))
    }

    @Test
    fun `inline for iterates a derived feature's values in tree order`() {
        val model = """
            package test::order

            class Message {
                refers priority: int = 1
                var seen: bool := false
            }

            class Station {
                contains messages: Message[0..*]

                derived refers active: Message[0..*] {
                    messages(self, active)
                    priority(active) > 0
                }

                redefine tran {
                    inline for (message in active) {
                        message.seen := true
                    }
                }
            }

            class Case {
                contains station: Station {
                    contains first: Message subsets messages
                    contains second: Message subsets messages
                    contains third: Message subsets messages {
                        redefine refers priority: int = 0
                    }
                    contains fourth: Message subsets messages
                    contains fifth: Message subsets messages
                    contains sixth: Message subsets messages
                }

                redefine tran {
                    inline station.main()
                }
            }
        """.trimIndent()

        val main = inlinedMain(model, "Case")

        val writes = main.lines().filter {
            "seen := true" in it
        }.map {
            it.trim()
        }
        assertThat(writes).containsExactly(
            "root.station.first.seen := true",
            "root.station.second.seen := true",
            "root.station.fourth.seen := true",
            "root.station.fifth.seen := true",
            "root.station.sixth.seen := true",
        )
    }

    @Test
    fun `a derived feature read in an inline if guard is decided by its holder's matches`() {
        val model = """
            package test::guard

            class Message {
                refers priority: int = 0
            }

            class Station {
                contains messages: Message[0..*]
                var busy: bool := false

                derived refers active: Message[0..*] {
                    messages(self, active)
                    priority(active) > 0
                }

                redefine tran {
                    inline if (active != nothing) {
                        busy := true
                    }
                }
            }

            class Case {
                contains quiet: Station {
                    contains idle: Message subsets messages
                }
                contains loud: Station {
                    contains urgent: Message subsets messages {
                        redefine refers priority: int = 2
                    }
                }

                redefine tran {
                    inline quiet.main()
                    inline loud.main()
                }
            }
        """.trimIndent()

        val main = inlinedMain(model, "Case")

        assertThat(main)
            .contains("root.loud.busy := true")
            .doesNotContain("root.quiet.busy := true")
    }

    @Test
    fun `a derived feature holding more or fewer instances than its multiplicity is a compile error`() {
        val model = """
            package test::multiplicity

            class Message {
                refers priority: int = 0
            }

            class Station {
                contains messages: Message[0..*]

                derived refers active: Message[1..2] {
                    messages(self, active)
                    priority(active) > 0
                }
            }

            class Case {
                contains quiet: Station
                contains crowded: Station {
                    contains first: Message subsets messages {
                        redefine refers priority: int = 1
                    }
                    contains second: Message subsets messages {
                        redefine refers priority: int = 1
                    }
                    contains third: Message subsets messages {
                        redefine refers priority: int = 1
                    }
                }
            }
        """.trimIndent()
        val multiplicity = parse(model, "multiplicity.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            runStage(multiplicity.classNamed("Case"))
        }

        assertThat(refusalsOf(exception)).containsExactlyInAnyOrder(
            Refusal("multiplicity.semantifyr:${lineOf(model, "contains quiet")}", "active", "(root.quiet)"),
            Refusal("multiplicity.semantifyr:${lineOf(model, "contains crowded")}", "active", "(root.crowded)"),
        )
    }

    @Test
    fun `a pattern call is a boolean in an inline if guard and in a runtime expression`() {
        val model = """
            package test::calls

            class Message {
                refers priority: int = 0
                var urgent: bool := false
            }

            pred pressing(message: Message) {
                priority(message) > 1
            }

            class Case {
                contains calm: Message
                contains loud: Message {
                    redefine refers priority: int = 2
                }

                redefine tran {
                    inline if (pressing(loud)) {
                        loud.urgent := true
                    }
                    inline if (pressing(calm)) {
                        calm.urgent := true
                    }
                    assume(pressing(calm))
                }
            }
        """.trimIndent()

        val main = inlinedMain(model, "Case")

        assertThat(main)
            .contains("root.loud.urgent := true")
            .doesNotContain("root.calm.urgent := true")
            .contains("assume(false)")
    }

    @Test
    fun `an inline if guard gives a pattern's input a value`() {
        val model = """
            package test::inputs

            class Queue {
                refers capacity: int = 2
            }

            pred above(queue: Queue, limit: int) {
                capacity(queue) > limit
            }

            class Case {
                contains queue: Queue
                var low: bool := false
                var high: bool := false

                redefine tran {
                    inline if (above(queue, 1)) {
                        low := true
                    }
                    inline if (above(queue, 4)) {
                        high := true
                    }
                }
            }
        """.trimIndent()

        val main = inlinedMain(model, "Case")

        assertThat(main)
            .contains("root.low := true")
            .doesNotContain("root.high := true")
    }

    @Test
    fun `a pattern with inputs called with two different inputs is matched from one store`() {
        val model = """
            package test::inputs

            class Queue {
                refers capacity: int = 2
            }

            pred above(queue: Queue, limit: int) {
                capacity(queue) > limit
            }

            class Case {
                contains small: Queue
                contains large: Queue {
                    redefine refers capacity: int = 5
                }
            }
        """.trimIndent()
        val inputs = parse(model, "inputs.semantifyr").single()
        val above = inputs.patternNamed("above")

        val matches = prepare(inputs.classNamed("Case"), OptimizationConfig.NONE) { prepared ->
            val session = prepared.compilationInjector.getInstance(PatternMatcher::class.java).open(prepared.context.instanceTree, listOf(above))
            listOf(BigInteger.ONE, BigInteger.valueOf(3)).map { limit ->
                val request = PatternMatcher.Request(above, mapOf("limit" to limit))
                session.matches(listOf(request)).getValue(request).map {
                    it.toString()
                }
            }
        }

        assertThat(matches).containsExactly(
            listOf("(root.small)", "(root.large)"),
            listOf("(root.large)"),
        )
    }

    @Test
    fun `a division by an input given zero is a compile error located on the division`() {
        val model = """
            package test::inputs

            class Queue {
                refers capacity: int = 2
            }

            pred share(queue: Queue, parts: int) {
                capacity(queue) / parts > 0
            }

            class Case {
                contains queue: Queue
                var shared: bool := false

                redefine tran {
                    inline if (share(queue, 0)) {
                        shared := true
                    }
                }
            }
        """.trimIndent()

        val exception = assertThrows<IllegalStateException> {
            inlinedMain(model, "Case")
        }

        assertThat(exception.message).startsWith("model.semantifyr:${lineOf(model, "capacity(queue) / parts")}: ")
    }

    @Test
    fun `a data parameter one block binds and another does not is an input of both`() {
        val model = """
            package test::inputs

            class Queue {
                refers capacity: int = 2
            }

            pred fits(queue: Queue, limit: int) {
                capacity(queue, limit)
            } or {
                capacity(queue) < limit
            }

            class Case {
                contains queue: Queue
                var exact: bool := false
                var roomy: bool := false
                var tight: bool := false

                redefine tran {
                    inline if (fits(queue, 2)) {
                        exact := true
                    }
                    inline if (fits(queue, 5)) {
                        roomy := true
                    }
                    inline if (fits(queue, 1)) {
                        tight := true
                    }
                }
            }
        """.trimIndent()

        val main = inlinedMain(model, "Case")

        assertThat(main)
            .contains("root.exact := true")
            .contains("root.roomy := true")
            .doesNotContain("root.tight := true")
    }

    @Test
    fun `a pattern gives another pattern's input the value it binds`() {
        val model = """
            package test::inputs

            class Queue {
                refers capacity: int = 2
                refers bound: int = 3
            }

            pred above(queue: Queue, limit: int) {
                capacity(queue) > limit
            }

            error pred overBound(queue: Queue) {
                bound(queue, limit)
                above(queue, limit)
            }

            class Case {
                contains small: Queue
                contains large: Queue {
                    redefine refers capacity: int = 5
                }
            }
        """.trimIndent()
        val inputs = parse(model, "inputs.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            runStage(inputs.classNamed("Case"))
        }

        assertThat(refusalsOf(exception)).containsExactly(Refusal("inputs.semantifyr:${lineOf(model, "contains large")}", "overBound", "(root.large)"))
    }

    @Test
    fun `a binding the stage's export reads cannot call a pattern`() {
        val model = """
            package test::early

            class Queue {
                refers capacity: int = 1
                refers busy: bool = large(self)
            }

            pred large(queue: Queue) {
                capacity(queue) > 2
            }

            error pred busyQueue(queue: Queue) {
                busy(queue)
            }

            class Case {
                contains queue: Queue
            }
        """.trimIndent()
        val early = parse(model, "early.semantifyr").single()

        val exception = assertThrows<IllegalStateException> {
            runStage(early.classNamed("Case"))
        }

        assertThat(exception.message).startsWith("early.semantifyr:${lineOf(model, "refers busy")}: ")
    }

    @Test
    fun `the standard patterns and the closure of children match the containment tree`() {
        val model = """
            package test::tree

            class Leaf

            class Branch {
                contains left: Leaf
                contains right: Leaf
            }

            global containment spare: Leaf

            class Case {
                contains branch: Branch
            }

            pred unheld(instance: Anything) {
                root(instance)
            }

            pred paired(first: Leaf, second: Leaf) {
                siblings(first, second)
            }

            pred below(ancestor: Case, descendant: Leaf) {
                Anything::children+(ancestor, descendant)
            }
        """.trimIndent()
        val tree = parse(model, "tree.semantifyr").single()
        val case = tree.classNamed("Case")

        assertThat(matchesOf(case, tree.patternNamed("unheld"))).containsExactlyInAnyOrder(
            "(root)",
            "(spare)",
        )
        assertThat(matchesOf(case, tree.patternNamed("paired"))).containsExactlyInAnyOrder(
            "(root.branch.left, root.branch.right)",
            "(root.branch.right, root.branch.left)",
        )
        assertThat(matchesOf(case, tree.patternNamed("below"))).containsExactlyInAnyOrder(
            "(root, root.branch.left)",
            "(root, root.branch.right)",
        )
    }

    private data class Refusal(
        val location: String,
        val source: String,
        val match: String,
    )

    private fun refusalsOf(exception: PatternViolationException): List<Refusal> {
        return exception.violations.map {
            Refusal(it.locationText, it.source.name, it.match.toString())
        }
    }

    private fun runStage(caseClass: ClassDeclaration) {
        prepare(caseClass, OptimizationConfig.NONE) {
            it.compilationInjector.getInstance(PatternStage::class.java).run(it.context)
        }
    }

    private fun matchesOf(
        caseClass: ClassDeclaration,
        pattern: PatternDeclaration,
    ): List<String> {
        return prepare(caseClass, OptimizationConfig.NONE) { prepared ->
            val request = PatternMatcher.Request(pattern, emptyMap())
            val session = prepared.compilationInjector.getInstance(PatternMatcher::class.java).open(prepared.context.instanceTree, listOf(pattern))
            session.matches(listOf(request)).getValue(request).map {
                it.toString()
            }
        }
    }

    private fun inlinedMain(
        source: String,
        caseName: String,
    ): String {
        val caseClass = parse(source, "model.semantifyr").single().classNamed(caseName)
        return prepare(caseClass, OptimizationConfig.NONE) {
            it.compilationInjector.getInstance(PatternStage::class.java).run(it.context)
            serializer.serializeFormatted(inlineAll(it).inlinedOxsts.mainTransition)
        }
    }

    private fun parse(vararg textsAndFileNames: String): List<OxstsModelPackage> {
        val resourceSet = resourceSetProvider.get()
        val packages = textsAndFileNames.toList().chunked(2).map {
            modelParseHelper.parse(it[0], URI.createURI(it[1]), resourceSet)
        }
        EcoreUtil.resolveAll(resourceSet)
        for (modelPackage in packages) {
            assertThat(modelPackage.eResource().errors).isEmpty()
        }
        return packages
    }

    private fun lineOf(
        source: String,
        text: String,
    ): Int {
        return source.lines().indexOfFirst {
            text in it
        } + 1
    }

    private fun OxstsModelPackage.classNamed(name: String): ClassDeclaration {
        return declarations.filterIsInstance<ClassDeclaration>().single {
            it.name == name
        }
    }

    private fun OxstsModelPackage.patternNamed(name: String): PatternDeclaration {
        return declarations.filterIsInstance<PatternDeclaration>().single {
            it.name == name
        }
    }

    companion object {
        private val LOOSE_CELLS = """
            package test::loose

            class Cell {
                refers content: any
            }

            pred empty(cell: Cell) {
                Cell(cell)
                !content(cell, _)
            }

            pred unset(cell: Cell) {
                content(cell) == nothing
            }

            pred set(cell: Cell) {
                content(cell) != nothing
            }

            class Case {
                contains blank: Cell
                contains whole: Cell {
                    redefine refers content: any = 1
                }
                contains fraction: Cell {
                    redefine refers content: any = 1.5
                }
                contains flag: Cell {
                    redefine refers content: any = true
                }
                contains label: Cell {
                    redefine refers content: any = "on"
                }
            }
        """.trimIndent()

        private val LIBRARY = """
            package test::library

            class Node {
                refers next: Node[0..1]
            }

            class Chain {
                contains head: Node[1]
            }

            error pred nodeWithoutNext(node: Node) {
                !next(node, _)
            }
        """.trimIndent()
    }

}
