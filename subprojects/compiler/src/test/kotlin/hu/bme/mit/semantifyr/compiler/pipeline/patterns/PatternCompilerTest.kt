/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel
import hu.bme.mit.semantifyr.oxsts.model.oxsts.EnumDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import java.math.BigInteger

class PatternCompilerTest : PatternEvaluationTestBase() {

    @Test
    fun `a negated transitive closure of a pattern matches the instances its steps do not reach`() {
        val junction = parse(testModel(javaClass, "junction.semantifyr"), "junction.semantifyr")

        val unreachable = matchesOf(junction.classNamed("Case"), junction.patternNamed("unreachableState"))

        assertThat(unreachable).containsExactly(listOf("root.light.blink"))
    }

    @Test
    fun `an aggregation over a pattern call and a bool read as truth select the greatest enabled priority`() {
        val priorities = parse(testModel(javaClass, "priorities.semantifyr"), "priorities.semantifyr")
        val case = priorities.classNamed("Case")

        val highest = matchesOf(case, priorities.patternNamed("highestPriority"))
        val ambiguous = matchesOf(case, priorities.patternNamed("ambiguousPriority"))

        assertThat(highest).containsExactlyInAnyOrder(
            listOf("root.decided", "root.decided.high"),
            listOf("root.tied", "root.tied.left"),
            listOf("root.tied", "root.tied.right"),
        )
        assertThat(ambiguous).containsExactly(listOf("root.tied"))
    }

    @Test
    fun `aggregations over no match give no least or greatest value and a count and sum of zero, over integers and reals`() {
        val aggregations = parse(testModel(javaClass, "empty_aggregations.semantifyr"), "empty_aggregations.semantifyr")
        val case = aggregations.classNamed("Case")

        assertThat(matchesOf(case, aggregations.patternNamed("leastAtMostOne"))).containsExactly(listOf("root.busy"))
        assertThat(matchesOf(case, aggregations.patternNamed("hasGreatest"))).containsExactly(listOf("root.busy"))
        assertThat(matchesOf(case, aggregations.patternNamed("leastRatioPositive"))).containsExactly(listOf("root.busy"))
        assertThat(matchesOf(case, aggregations.patternNamed("greatestRatioBelowOne"))).containsExactly(listOf("root.busy"))
        assertThat(matchesOf(case, aggregations.patternNamed("ratiosSumTo"))).containsExactlyInAnyOrder(
            listOf("root.idle", 0.0),
            listOf("root.busy", 1.0),
        )
        assertThat(matchesOf(case, aggregations.patternNamed("countsNone"))).containsExactly(listOf("root.idle"))
        assertThat(matchesOf(case, aggregations.patternNamed("sumsTo"))).containsExactlyInAnyOrder(
            listOf("root.idle", BigInteger.ZERO),
            listOf("root.busy", BigInteger.valueOf(4)),
        )
    }

    @Test
    fun `real, enumeration, string, and bool values are read and compared`() {
        val values = parse(testModel(javaClass, "value_kinds.semantifyr"), "value_kinds.semantifyr")
        val case = values.classNamed("Case")

        assertThat(matchesOf(case, values.patternNamed("dim"))).containsExactly(listOf("root.plain"))
        assertThat(matchesOf(case, values.patternNamed("green"))).containsExactly(listOf("root.changed"))
        assertThat(matchesOf(case, values.patternNamed("relabelled"))).containsExactly(listOf("root.changed"))
        assertThat(matchesOf(case, values.patternNamed("off"))).containsExactly(listOf("root.changed"))
    }

    @Test
    fun `a global feature is a relation of its instances and a global value a function of nothing`() {
        val model = """
            package patterns::globals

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
        val globals = parse(model, "globals.semantifyr")

        assertThat(matchesOf(globals.classNamed("Case"), globals.patternNamed("overLimit"))).containsExactly(listOf("spare"))
    }

    @Test
    fun `an any-typed read into a typed variable matches the values of that type only`() {
        val model = """
            package patterns::loose

            class Cell {
                refers content: any
            }

            error pred whole(cell: Cell, value: int) {
                content(cell, value)
            }

            class Case {
                contains number: Cell {
                    redefine refers content: any = 1
                }
                contains fraction: Cell {
                    redefine refers content: any = 1.5
                }
                contains flag: Cell {
                    redefine refers content: any = true
                }
            }
        """.trimIndent()
        val loose = parse(model, "loose.semantifyr")

        assertThat(matchesOf(loose.classNamed("Case"), loose.patternNamed("whole"))).containsExactly(listOf("root.number", BigInteger.ONE))
    }

    @Test
    fun `an aggregation keeps repeated variables, transitive closures, and anonymous columns`() {
        val aggregations = parse(testModel(javaClass, "aggregated_variables.semantifyr"), "aggregated_variables.semantifyr")
        val case = aggregations.classNamed("Case")

        assertThat(matchesOf(case, aggregations.patternNamed("oneLoop"))).containsExactly(listOf("root.chain"))
        assertThat(matchesOf(case, aggregations.patternNamed("reachesTwo"))).containsExactlyInAnyOrder(
            listOf("root.chain.third"),
            listOf("root.chain.fork"),
        )
        assertThat(matchesOf(case, aggregations.patternNamed("twoByAnonymous"))).containsExactly(listOf("root.chain.fork"))
        assertThat(matchesOf(case, aggregations.patternNamed("twoByNamed"))).containsExactly(listOf("root.chain.fork"))
    }

    @Test
    fun `an absent value matches no term and matches the tests of absence`() {
        val model = """
            package patterns::absence

            class Port {
                refers capacity: int
            }

            error pred small(port: Port) {
                capacity(port) < 1
            }

            error pred unset(port: Port) {
                capacity(port) == nothing
            }

            error pred unsetRelationally(port: Port) {
                Port(port)
                !capacity(port, _)
            }

            error pred set(port: Port) {
                capacity(port) != nothing
            }

            class Case {
                contains open: Port
                contains closed: Port {
                    redefine refers capacity: int = 0
                }
            }
        """.trimIndent()
        val absence = parse(model, "absence.semantifyr")
        val case = absence.classNamed("Case")

        assertThat(matchesOf(case, absence.patternNamed("small"))).containsExactly(listOf("root.closed"))
        assertThat(matchesOf(case, absence.patternNamed("unset"))).containsExactly(listOf("root.open"))
        assertThat(matchesOf(case, absence.patternNamed("unsetRelationally"))).containsExactly(listOf("root.open"))
        assertThat(matchesOf(case, absence.patternNamed("set"))).containsExactly(listOf("root.closed"))
    }

    @Test
    fun `an any-typed feature compares with an int and a real by the kind of value it holds`() {
        val model = """
            package patterns::loose

            class Cell {
                refers content: any = 1
            }

            error pred aboveOne(cell: Cell) {
                content(cell) > 1
            }

            error pred one(cell: Cell) {
                content(cell) == 1
            }

            error pred halfway(cell: Cell) {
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
        val loose = parse(model, "loose.semantifyr")
        val case = loose.classNamed("Case")

        assertThat(matchesOf(case, loose.patternNamed("aboveOne"))).containsExactly(listOf("root.fraction"))
        assertThat(matchesOf(case, loose.patternNamed("one"))).containsExactly(listOf("root.whole"))
        assertThat(matchesOf(case, loose.patternNamed("halfway"))).containsExactlyInAnyOrder(
            listOf("root.whole"),
            listOf("root.fraction"),
        )
    }

    @Test
    fun `a negated read of an any-typed feature holds only where the feature holds no value of any kind`() {
        val loose = parse(testModel(javaClass, "loose_cells.semantifyr"), "loose_cells.semantifyr")

        assertThat(matchesOf(loose.classNamed("Case"), loose.patternNamed("empty"))).containsExactly(listOf("root.blank"))
    }

    @Test
    fun `the absence tests of an any-typed feature tell a value of any kind from none`() {
        val loose = parse(testModel(javaClass, "loose_cells.semantifyr"), "loose_cells.semantifyr")
        val case = loose.classNamed("Case")

        assertThat(matchesOf(case, loose.patternNamed("unset"))).containsExactly(listOf("root.blank"))
        assertThat(matchesOf(case, loose.patternNamed("set"))).containsExactlyInAnyOrder(
            listOf("root.whole"),
            listOf("root.fraction"),
            listOf("root.flag"),
            listOf("root.label"),
            listOf("root.color"),
        )
    }

    @Test
    fun `a pattern gives another pattern's input the value it binds`() {
        val model = """
            package patterns::inputs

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
        val inputs = parse(model, "inputs.semantifyr")

        assertThat(matchesOf(inputs.classNamed("Case"), inputs.patternNamed("overBound"))).containsExactly(listOf("root.large"))
    }

    @Test
    fun `the standard patterns and the closure of children match the containment tree`() {
        val model = """
            package patterns::tree

            class Leaf

            class Branch {
                contains left: Leaf
                contains right: Leaf
            }

            global containment spare: Leaf

            class Case {
                contains branch: Branch
            }

            error pred unheld(instance: Anything) {
                uncontained(instance)
            }

            error pred paired(first: Leaf, second: Leaf) {
                siblings(first, second)
            }

            error pred below(ancestor: Case, descendant: Leaf) {
                Anything::children+(ancestor, descendant)
            }
        """.trimIndent()
        val tree = parse(model, "tree.semantifyr")
        val case = tree.classNamed("Case")

        assertThat(matchesOf(case, tree.patternNamed("unheld"))).containsExactlyInAnyOrder(
            listOf("root"),
            listOf("spare"),
        )
        assertThat(matchesOf(case, tree.patternNamed("paired"))).containsExactlyInAnyOrder(
            listOf("root.branch.left", "root.branch.right"),
            listOf("root.branch.right", "root.branch.left"),
        )
        assertThat(matchesOf(case, tree.patternNamed("below"))).containsExactlyInAnyOrder(
            listOf("root", "root.branch.left"),
            listOf("root", "root.branch.right"),
        )
    }

    @Test
    fun `a negated read of an any-typed feature naming a variable used nowhere else reads like an anonymous one`() {
        val loose = parse(testModel(javaClass, "loose_cells.semantifyr"), "loose_cells.semantifyr")

        assertThat(matchesOf(loose.classNamed("Case"), loose.patternNamed("emptyNamed"))).containsExactly(listOf("root.blank"))
    }

    @Test
    fun `a negated read of an any-typed feature naming a bound variable tests the kind of that variable`() {
        val loose = parse(testModel(javaClass, "loose_cells.semantifyr"), "loose_cells.semantifyr")

        assertThat(matchesOf(loose.classNamed("Case"), loose.patternNamed("lacksOne"))).containsExactlyInAnyOrder(
            listOf("root.blank"),
            listOf("root.fraction"),
            listOf("root.flag"),
            listOf("root.label"),
            listOf("root.color"),
        )
    }

    @Test
    fun `an any-typed feature read as a truth literal holds where it holds true`() {
        val loose = parse(testModel(javaClass, "loose_cells.semantifyr"), "loose_cells.semantifyr")
        val case = loose.classNamed("Case")

        assertThat(matchesOf(case, loose.patternNamed("flagged"))).containsExactly(listOf("root.flag"))
        assertThat(matchesOf(case, loose.patternNamed("unflagged"))).containsExactlyInAnyOrder(
            listOf("root.blank"),
            listOf("root.whole"),
            listOf("root.fraction"),
            listOf("root.label"),
            listOf("root.color"),
        )
    }

    @Test
    fun `real, enumeration, and string values are pattern outputs, and an integer is assigned to a real`() {
        val model = """
            package patterns::outputs

            enum Color {
                Red,
                Green,
            }

            class Item {
                refers color: Color = Color::Green
                refers label: string = "main"
                refers weight: int = 2
            }

            error pred described(item: Item, color: Color, label: string, ratio: real) {
                color(item, color)
                label(item, label)
                ratio == weight(item)
            }

            class Case {
                contains item: Item
            }
        """.trimIndent()
        val outputs = parse(model, "outputs.semantifyr")
        val green = outputs.declarations.filterIsInstance<EnumDeclaration>().single().literals.single {
            it.name == "Green"
        }

        assertThat(matchesOf(outputs.classNamed("Case"), outputs.patternNamed("described"))).containsExactly(listOf("root.item", green, "main", 2.0))
    }

    @Test
    fun `a computed negative zero joins a stored zero, in a call and in a negated call`() {
        val model = """
            package patterns::zeros

            class Tank {
                refers level: real = 0.0
                refers reading: real = 0.0
            }

            pred drained(tank: Tank, result: real) {
                result == level(tank) * -1.0
            }

            error pred readsDrained(tank: Tank) {
                drained(tank, value)
                reading(tank, value)
            }

            error pred missesDrained(tank: Tank) {
                Tank(tank)
                result == level(tank) * -1.0
                !reading(tank, result)
            }

            class Case {
                contains empty: Tank
                contains misread: Tank {
                    redefine refers reading: real = 1.0
                }
            }
        """.trimIndent()
        val zeros = parse(model, "zeros.semantifyr")
        val case = zeros.classNamed("Case")

        assertThat(matchesOf(case, zeros.patternNamed("readsDrained"))).containsExactly(listOf("root.empty"))
        assertThat(matchesOf(case, zeros.patternNamed("missesDrained"))).containsExactly(listOf("root.misread"))
    }

    @Test
    fun `equal instances are matched by an equality of instance variables`() {
        val model = """
            package patterns::equality

            class Node {
                refers next: Node[0..1]
            }

            error pred looped(node: Node) {
                next(node, target)
                node == target
            }

            class Case {
                contains loop: Node {
                    redefine refers next: Node[0..1] = self
                }
                contains line: Node {
                    redefine refers next: Node[0..1] = loop
                }
            }
        """.trimIndent()
        val equality = parse(model, "equality.semantifyr")

        assertThat(matchesOf(equality.classNamed("Case"), equality.patternNamed("looped"))).containsExactly(listOf("root.loop"))
    }

    @Test
    fun `an aggregation shares a variable its clause binds outside it, but not an anonymous one`() {
        val model = """
            package patterns::sharing

            class Message {
                refers priority: int = 1
            }

            class Sender {
                contains sent: Message[0..*]
            }

            error pred highestOfItsSender(message: Message) {
                sent(sender, message)
                priority(message) == max { sent(sender, other) -> priority(other) }
            }

            error pred lowest(message: Message) {
                sent(_, message)
                priority(message) == min { sent(_, other) -> priority(other) }
            }

            class Case {
                contains quiet: Sender {
                    contains only: Message subsets sent {
                        redefine refers priority: int = 2
                    }
                }
                contains loud: Sender {
                    contains first: Message subsets sent
                    contains second: Message subsets sent {
                        redefine refers priority: int = 3
                    }
                }
            }
        """.trimIndent()
        val sharing = parse(model, "sharing.semantifyr")
        val case = sharing.classNamed("Case")

        assertThat(matchesOf(case, sharing.patternNamed("highestOfItsSender"))).containsExactlyInAnyOrder(
            listOf("root.quiet.only"),
            listOf("root.loud.second"),
        )
        assertThat(matchesOf(case, sharing.patternNamed("lowest"))).containsExactly(listOf("root.loud.first"))
    }

    @Test
    fun `a pattern calls a derived feature as a relation, held by instances of subclasses too`() {
        val model = """
            package patterns::derived

            class Message {
                refers priority: int = 1
            }

            class Station {
                contains messages: Message[0..*]

                derived refers urgent: Message[0..*] {
                    messages(self, urgent)
                    priority(urgent) > 1
                }
            }

            class Relay : Station

            error pred hasUrgent(station: Station) {
                urgent(station, _)
            }

            class Case {
                contains calm: Station {
                    contains only: Message subsets messages
                }
                contains relay: Relay {
                    contains loud: Message subsets messages {
                        redefine refers priority: int = 2
                    }
                }
            }
        """.trimIndent()
        val derived = parse(model, "derived.semantifyr")

        assertThat(matchesOf(derived.classNamed("Case"), derived.patternNamed("hasUrgent"))).containsExactly(listOf("root.relay"))
    }

    @Test
    fun `a pattern of values alone matches its values`() {
        val model = """
            package patterns::values

            global reference limit: int = 3

            error pred limitOf(value: int) {
                limit(value)
            }

            class Case
        """.trimIndent()
        val values = parse(model, "values.semantifyr")

        assertThat(matchesOf(values.classNamed("Case"), values.patternNamed("limitOf"))).containsExactly(listOf(BigInteger.valueOf(3)))
    }

    @Test
    fun `an any-typed feature differs by != from a value of another kind, and equals a value of its own kind only`() {
        val loose = parse(testModel(javaClass, "loose_cells.semantifyr"), "loose_cells.semantifyr")
        val case = loose.classNamed("Case")

        assertThat(matchesOf(case, loose.patternNamed("notOne"))).containsExactlyInAnyOrder(
            listOf("root.fraction"),
            listOf("root.flag"),
            listOf("root.label"),
            listOf("root.color"),
        )
        assertThat(matchesOf(case, loose.patternNamed("red"))).containsExactly(listOf("root.color"))
    }

}
