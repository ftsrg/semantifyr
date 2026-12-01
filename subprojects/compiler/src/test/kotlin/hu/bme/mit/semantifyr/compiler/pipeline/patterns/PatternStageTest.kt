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
import hu.bme.mit.semantifyr.compiler.pipeline.instantiation.OxstsInstantiator
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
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
import org.eclipse.xtext.testing.util.ParseHelper
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.assertThrows
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path

@InjectWithOxsts
class PatternStageTest {

    @Inject
    private lateinit var parseHelper: ParseHelper<OxstsModelPackage>

    @Inject
    private lateinit var resourceSetProvider: Provider<XtextResourceSet>

    @Inject
    private lateinit var injector: Injector

    @TempDir
    lateinit var temporaryDirectory: Path

    @Test
    fun `a helper pattern an error predicate calls matches every transition step`() {
        val junction = parse(testModel(javaClass, "junction.semantifyr"), "junction.semantifyr").single()

        val evaluation = instantiate(junction.classNamed("NorthCanTurnGreen")) { compilationInjector, instantiated ->
            compilationInjector.getInstance(PatternStage::class.java).evaluate(instantiated)
        }

        val steps = evaluation.matchesOf(junction.patternNamed("step")).map {
            it.toString()
        }
        assertThat(steps).containsExactlyInAnyOrder(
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
            check(junction.classNamed("NorthCanTurnGreen"))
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
            check(case.classNamed("Case"))
        }

        assertThat(exception.message).isEqualTo("model.semantifyr:${lineOf(model, "contains chain")}: Error predicate 'nodeWithoutNext' matches (root.chain.head)")
    }

    @Test
    fun `a package the case does not reach through imports contributes no error predicate`() {
        val unrelated = """
            package test::unrelated

            import test::library

            error pred everyChain(Chain chain) <->
                Chain(chain).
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
            check(case.classNamed("Case"))
        }

        val violated = exception.violations.map {
            it.declaration.name
        }
        assertThat(violated).containsExactly("nodeWithoutNext")
    }

    @Test
    fun `an error predicate on the value a binding gives finds the queue that cannot hold a message`() {
        val source = testModel(javaClass, "queues.semantifyr")
        val queues = parse(source, "queues.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            check(queues.classNamed("Case"))
        }

        assertThat(exception.message.orEmpty().lines()).containsExactlyInAnyOrder(
            "queues.semantifyr:${lineOf(source, "contains broken")}: Error predicate 'nonPositiveCapacity' matches (root.broken)",
            "queues.semantifyr:${lineOf(source, "contains small")}: Error predicate 'overfullQueue' matches (root.small)",
        )
    }

    @Test
    fun `a function giving a state's highest enabled priority selects the highest-priority transition`() {
        val source = testModel(javaClass, "priorities.semantifyr")
        val priorities = parse(source, "priorities.semantifyr").single()

        val evaluation = instantiate(priorities.classNamed("Case")) { compilationInjector, instantiated ->
            compilationInjector.getInstance(PatternStage::class.java).evaluate(instantiated)
        }

        val highest = evaluation.matchesOf(priorities.patternNamed("highestPriority")).map {
            it.toString()
        }
        assertThat(highest).containsExactlyInAnyOrder(
            "(root.decided, root.decided.high)",
            "(root.tied, root.tied.left)",
            "(root.tied, root.tied.right)",
        )
        val ambiguous = evaluation.matchesOf(priorities.patternNamed("ambiguousPriority")).map {
            it.toString()
        }
        assertThat(ambiguous).containsExactly("(root.tied)")
    }

    @Test
    fun `a function of several cases gives each message the value of the case its condition selects`() {
        val source = testModel(javaClass, "urgency.semantifyr")
        val urgency = parse(source, "urgency.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            check(urgency.classNamed("Case"))
        }

        assertThat(exception.message).isEqualTo("urgency.semantifyr:${lineOf(source, "contains busy")}: Error predicate 'overloadedQueue' matches (root.busy)")
    }

    @Test
    fun `cases of a function that hold together and give different values are a compile error`() {
        val model = """
            package test::heaviness

            class Message {
                refers urgent: bool = false
            }

            int heaviness(Message message) =
                Message(message) -> 1
            ;
                urgent(message) -> 2.

            error pred heavyMessage(Message message) <->
                heaviness(message) > 1.

            class Case {
                contains plain: Message
                contains pressing: Message {
                    redefine refers urgent: bool = true
                }
            }
        """.trimIndent()
        val heaviness = parse(model, "heaviness.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            check(heaviness.classNamed("Case"))
        }

        assertThat(exception.message).isEqualTo("heaviness.semantifyr:${lineOf(model, "contains pressing")}: Function 'heaviness' has several values for (root.pressing)")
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

            error pred overLimit(Queue queue) <->
                spare(queue),
                capacity(queue) > limit().

            class Case {
                contains queue: Queue
            }
        """.trimIndent()
        val globals = parse(model, "globals.semantifyr").single()

        val exception = assertThrows<PatternViolationException> {
            check(globals.classNamed("Case"))
        }

        assertThat(exception.message).isEqualTo("globals.semantifyr:${lineOf(model, "global containment spare")}: Error predicate 'overLimit' matches (spare)")
    }

    private fun check(caseClass: ClassDeclaration) {
        instantiate(caseClass) { compilationInjector, instantiated ->
            val evaluation = compilationInjector.getInstance(PatternStage::class.java).evaluate(instantiated)
            compilationInjector.getInstance(ErrorPredicateReporter::class.java).report(evaluation, instantiated)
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
        val created = compilationInjector.getInstance(InlinedOxstsModelCreator::class.java).create(caseClass, temporaryDirectory)
        val request = CompilationRequest(
            inlinedOxsts = created.inlinedOxsts,
            outputDirectory = temporaryDirectory,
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

            error pred nodeWithoutNext(Node node) <->
                !next(node, _).
        """.trimIndent()
    }

}
