/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import com.google.inject.Injector
import com.google.inject.Provider
import hu.bme.mit.semantifyr.compiler.pipeline.CompilationModule
import hu.bme.mit.semantifyr.compiler.pipeline.CompilationRequest
import hu.bme.mit.semantifyr.compiler.pipeline.InlinedOxstsModelCreator
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.context.InstantiatedCompilationContext
import hu.bme.mit.semantifyr.compiler.pipeline.inlining.OxstsInliner
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.OxstsInstantiator
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.utils.serializeFormatted
import hu.bme.mit.semantifyr.compiler.scopes.withCompilationScopeBlocking
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.TestModels.testModel
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import hu.bme.mit.semantifyr.oxsts.model.oxsts.PatternDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.eclipse.emf.common.util.URI
import org.eclipse.emf.ecore.util.EcoreUtil
import org.eclipse.xtext.resource.XtextResourceSet
import org.eclipse.xtext.serializer.ISerializer
import org.eclipse.xtext.testing.util.ParseHelper
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

@InjectWithOxsts
class PatternStageTest {

    @Inject
    private lateinit var parseHelper: ParseHelper<OxstsModelPackage>

    @Inject
    private lateinit var resourceSetProvider: Provider<XtextResourceSet>

    @Inject
    private lateinit var injector: Injector

    @Inject
    private lateinit var serializer: ISerializer

    @TempDir
    lateinit var temporaryDirectory: Path

    @Test
    fun `a helper pattern an error predicate calls matches every transition step`() {
        val junction = parse(testModel(javaClass, "junction.semantifyr"), "junction.semantifyr").single()

        val matches = matchesOf(junction.classNamed("NorthCanTurnGreen"), junction.patternNamed("step"))

        assertThat(matches).containsExactlyInAnyOrder(
            "(root.north.red, root.north.green)",
            "(root.north.green, root.north.yellow)",
            "(root.north.yellow, root.north.red)",
            "(root.east.red, root.east.green)",
            "(root.east.green, root.east.yellow)",
            "(root.east.yellow, root.east.red)",
            "(root.pedestrians.stop, root.pedestrians.walk)",
            "(root.pedestrians.walk, root.pedestrians.stop)",
        )
    }

    @Test
    fun `an error predicate match is a compile error located on the declaration of its first argument`() {
        val source = testModel(javaClass, "junction.semantifyr")
        val junction = parse(source, "junction.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            runStage(junction.classNamed("NorthCanTurnGreen"))
        }

        assertThat(exception.violations).hasSize(1)
        assertThat(exception.message).isEqualTo("junction.semantifyr:${lineOf(source, "contains blink")}: Error predicate 'unreachableState' matches (root.pedestrians.blink)")
    }

    @Test
    fun `an instance a library declaration creates is located on the nearest declaration of the case's package`() {
        val model = """
            package test::model

            import test::library

            @VerificationCase
            class Case {
                contains chain: Chain
            }
        """.trimIndent()
        val case = parse(LIBRARY, "library.semantifyr", model, "model.semantifyr").last()

        val exception = assertThrows<PatternViolationException> {
            runStage(case.classNamed("Case"))
        }

        assertThat(exception.message).isEqualTo("model.semantifyr:${lineOf(model, "contains chain")}: Error predicate 'nodeWithoutNext' matches (root.chain.head)")
    }

    @Test
    fun `a package the case neither imports nor takes a class from contributes no error predicate`() {
        val unrelated = """
            package test::unrelated

            import test::library

            error pred everyChain(chain: Chain) {
                Chain(chain)
            }
        """.trimIndent()
        val model = """
            package test::model

            import test::library

            @VerificationCase
            class Case {
                contains chain: Chain
            }
        """.trimIndent()
        val case = parse(LIBRARY, "library.semantifyr", unrelated, "unrelated.semantifyr", model, "model.semantifyr").last()

        val exception = assertThrows<PatternViolationException> {
            runStage(case.classNamed("Case"))
        }

        assertThat(exception.message).doesNotContain("everyChain")
    }

    @Test
    fun `a package declaring the class of an instance contributes its error predicates without an import`() {
        val model = """
            package test::model

            @VerificationCase
            class Case {
                contains chain: test::library::Chain
            }
        """.trimIndent()
        val case = parse(LIBRARY, "library.semantifyr", model, "model.semantifyr").last()

        val exception = assertThrows<PatternViolationException> {
            runStage(case.classNamed("Case"))
        }

        assertThat(exception.message).contains("Error predicate 'nodeWithoutNext' matches (root.chain.head)")
    }

    @Test
    fun `an error predicate on the value a binding gives finds the queue that cannot hold a message`() {
        val source = testModel(javaClass, "queues.semantifyr")
        val queues = parse(source, "queues.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            runStage(queues.classNamed("Case"))
        }

        assertThat(exception.message.orEmpty().lines()).containsExactlyInAnyOrder(
            "queues.semantifyr:${lineOf(source, "contains broken")}: Error predicate 'nonPositiveCapacity' matches (root.broken)",
            "queues.semantifyr:${lineOf(source, "contains small")}: Error predicate 'overfullQueue' matches (root.small)",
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
    fun `counted helper patterns weigh the messages of a queue`() {
        val model = """
            package test::urgency

            class Message {
                refers urgent: bool = false
            }

            class Queue {
                refers capacity: int = 4
                contains messages: Message[0..*]
            }

            pred urgentMessage(queue: Queue, message: Message) {
                messages(queue, message)
                urgent(message)
            }

            pred calmMessage(queue: Queue, message: Message) {
                messages(queue, message)
                !urgent(message)
            }

            error pred overloadedQueue(queue: Queue) {
                2 * count { urgentMessage(queue, _) } + count { calmMessage(queue, _) } > capacity(queue)
            }

            class Case {
                contains calm: Queue {
                    contains first: Message subsets messages
                    contains second: Message subsets messages
                }
                contains busy: Queue {
                    contains first: Message subsets messages {
                        redefine refers urgent: bool = true
                    }
                    contains second: Message subsets messages {
                        redefine refers urgent: bool = true
                    }
                    contains third: Message subsets messages
                }
            }
        """.trimIndent()
        val urgency = parse(model, "urgency.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            runStage(urgency.classNamed("Case"))
        }

        assertThat(exception.message).isEqualTo("urgency.semantifyr:${lineOf(model, "contains busy")}: Error predicate 'overloadedQueue' matches (root.busy)")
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

        assertThat(exception.message).isEqualTo("globals.semantifyr:${lineOf(model, "global containment spare")}: Error predicate 'overLimit' matches (spare)")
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
    fun `a division by zero is a compile error located on the division unless the clause rules it out`() {
        val model = """
            package test::division

            class Queue {
                refers capacity: int = 0
            }

            pred guarded(queue: Queue) {
                capacity(queue) != 0
                10 / capacity(queue) > 1
            }

            error pred spread(queue: Queue) {
                100 / capacity(queue) > 1
            }

            class Case {
                contains queue: Queue
            }
        """.trimIndent()
        val division = parse(model, "division.semantifyr").single()

        val guarded = matchesOf(division.classNamed("Case"), division.patternNamed("guarded"))
        val exception = assertThrows<IllegalStateException> {
            runStage(division.classNamed("Case"))
        }

        assertThat(guarded).isEmpty()
        assertThat(exception.message).isEqualTo("division.semantifyr:${lineOf(model, "100 / capacity(queue)")}: Pattern 'spread' divides by zero")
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

        assertThat(exception.message).isEqualTo("invariant.semantifyr:${lineOf(model, "contains full")}: Error predicate 'overfull' matches (root.full)")
    }

    @Test
    fun `a derived feature holds its matches and inline for iterates them in tree order`() {
        val main = inlinedMain(
            DERIVED,
            "Case",
        )

        assertThat(main).containsSubsequence(
            "root.station.second.seen := true",
            "root.station.fourth.seen := true",
        )
        assertThat(main).doesNotContain("root.station.first.seen", "root.station.third.seen")
    }

    @Test
    fun `a derived feature read in an inline if guard is decided by its matches`() {
        val main = inlinedMain(DERIVED, "Case")

        assertThat(main).contains("root.station.busy := true")
    }

    @Test
    fun `a pattern call in an inline if guard is decided by the pattern's matches`() {
        val main = inlinedMain(DERIVED, "Case")

        assertThat(main)
            .contains("root.station.second.urgent := true")
            .doesNotContain("root.station.first.urgent")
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

        assertThat(exception.message).isEqualTo("inputs.semantifyr:${lineOf(model, "contains large")}: Error predicate 'overBound' matches (root.large)")
    }

    @Test
    fun `a derived feature holding more instances than its multiplicity is a compile error`() {
        val model = DERIVED.replace("derived refers active: Message[0..*]", "derived refers active: Message[0..1]")
        val derived = parse(model, "derived.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            runStage(derived.classNamed("Case"))
        }

        assertThat(exception.message).isEqualTo("derived.semantifyr:${lineOf(model, "contains station")}: Derived feature 'active' of root.station holds 2 instance(s), outside its multiplicity [0..1]")
    }

    @Test
    fun `a binding the patterns read cannot call a pattern`() {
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

        assertThat(exception.message).isEqualTo("early.semantifyr:${lineOf(model, "refers busy")}: 'large' is computed by a pattern, which is evaluated after instantiation, so it cannot be read here")
    }

    private fun runStage(caseClass: ClassDeclaration) {
        instantiate(caseClass) { compilationInjector, instantiated ->
            compilationInjector.getInstance(PatternStage::class.java).run(instantiated)
        }
    }

    private fun matchesOf(
        caseClass: ClassDeclaration,
        pattern: PatternDeclaration,
    ): List<String> {
        return instantiate(caseClass) { compilationInjector, instantiated ->
            val result = compilationInjector.getInstance(PatternEvaluator::class.java).evaluate(instantiated.instanceTree, listOf(pattern))
            result.evaluation.matchesOf(pattern).map {
                it.toString()
            }
        }
    }

    private fun inlinedMain(
        source: String,
        caseName: String,
    ): String {
        val caseClass = parse(source, "derived.semantifyr").single().classNamed(caseName)
        return instantiate(caseClass) { compilationInjector, instantiated ->
            compilationInjector.getInstance(PatternStage::class.java).run(instantiated)
            val inlined = compilationInjector.getInstance(OxstsInliner::class.java).inline(instantiated)
            serializer.serializeFormatted(inlined.inlinedOxsts.mainTransition)
        }
    }

    private fun <T> instantiate(
        caseClass: ClassDeclaration,
        action: (Injector, InstantiatedCompilationContext) -> T,
    ): T {
        val compilationInjector = injector.createChildInjector(
            CompilationModule(
                ArtifactConfig.NONE,
                OptimizationConfig.NONE,
            ),
        )
        // every compilation writes its inlined model to a directory of its own
        val outputDirectory = Files.createTempDirectory(temporaryDirectory, "compilation")
        val created = compilationInjector.getInstance(InlinedOxstsModelCreator::class.java).create(caseClass, outputDirectory)
        val request = CompilationRequest(
            inlinedOxsts = created.inlinedOxsts,
            outputDirectory = outputDirectory,
        )
        return withCompilationScopeBlocking(request) {
            val instantiated = compilationInjector.getInstance(OxstsInstantiator::class.java).instantiate(created)
            action(compilationInjector, instantiated)
        }
    }

    private fun parse(vararg textsAndFileNames: String): List<OxstsModelPackage> {
        val resourceSet = resourceSetProvider.get()
        val packages = textsAndFileNames.toList().chunked(2).map {
            parseHelper.parse(it[0], URI.createURI(it[1]), resourceSet)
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

        private val DERIVED = """
            package test::derived

            class Message {
                refers priority: int = 0
                var seen: bool := false
                var urgent: bool := false
            }

            class Station {
                contains messages: Message[0..*]
                var busy: bool := false

                derived refers active: Message[0..*] {
                    messages(self, active)
                    priority(active) > 0
                }

                redefine tran {
                    inline for (message in active) {
                        message.seen := true
                    }
                    inline if (active != nothing) {
                        busy := true
                    }
                    inline for (message in messages) {
                        inline if (pressing(message)) {
                            message.urgent := true
                        }
                    }
                }
            }

            pred pressing(message: Message) {
                priority(message) > 1
            }

            class Case {
                contains station: Station {
                    contains first: Message subsets messages
                    contains second: Message subsets messages {
                        redefine refers priority: int = 2
                    }
                    contains third: Message subsets messages
                    contains fourth: Message subsets messages {
                        redefine refers priority: int = 1
                    }
                }

                redefine tran {
                    inline station.main()
                }
            }
        """.trimIndent()
    }

}
