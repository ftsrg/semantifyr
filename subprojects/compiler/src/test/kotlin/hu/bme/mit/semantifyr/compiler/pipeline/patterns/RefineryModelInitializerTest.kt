/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.patterns

import com.google.inject.Inject
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.oxsts.lang.semantics.PatternType
import hu.bme.mit.semantifyr.oxsts.lang.utils.SourceLocation
import hu.bme.mit.semantifyr.oxsts.model.oxsts.OxstsModelPackage
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.eclipse.xtext.testing.validation.ValidationTestHelper
import org.junit.jupiter.api.Test
import tools.refinery.store.model.ModelStore
import tools.refinery.store.query.interpreter.QueryInterpreterAdapter
import tools.refinery.store.query.view.KeyOnlyView
import tools.refinery.store.query.view.SymbolView
import java.math.BigInteger

class RefineryModelInitializerTest : PatternEvaluationTestBase() {

    @Inject
    private lateinit var validationTestHelper: ValidationTestHelper

    @Test
    fun `an instance is in the view of its class and of every superclass`() {
        val model = """
            package patterns::classes

            class Queue

            class LargeQueue : Queue

            class Case {
                contains small: Queue
                contains large: LargeQueue
            }
        """.trimIndent()
        val classes = parse(model, "classes.semantifyr")

        val contents = contentsOf(classes) {
            listOf(
                it.classViewOf(classes.classNamed("Queue")),
                it.classViewOf(classes.classNamed("LargeQueue")),
            )
        }

        assertThat(contents).containsExactly(
            setOf(listOf("root.small"), listOf("root.large")),
            setOf(listOf("root.large")),
        )
    }

    @Test
    fun `a class feature links each holder to the instances it holds`() {
        val model = """
            package patterns::links

            class Message

            class Queue {
                contains messages: Message[0..*]
            }

            class Case {
                contains queue: Queue {
                    contains first: Message subsets messages
                }
            }
        """.trimIndent()
        val links = parse(model, "links.semantifyr")

        val contents = contentsOf(links) {
            listOf(
                it.linkViewOf(links.classNamed("Queue").featureNamed("messages")),
            )
        }

        assertThat(contents.single()).containsExactly(listOf("root.queue", "root.queue.first"))
    }

    @Test
    fun `a feature of a feature's block links each instance of that feature to the instances it holds`() {
        val model = """
            package patterns::blocks

            class Message

            class Queue

            class Case {
                contains queue: Queue {
                    contains first: Message
                }
                contains other: Queue
            }
        """.trimIndent()
        val blocks = parse(model, "blocks.semantifyr")
        val first = blocks.classNamed("Case").featureNamed("queue").innerFeatures.single()

        val contents = contentsOf(blocks) {
            listOf(
                it.linkViewOf(first),
            )
        }

        assertThat(contents.single()).containsExactly(listOf("root.queue", "root.queue.first"))
    }

    @Test
    fun `a global feature is filled without a holder`() {
        val model = """
            package patterns::globals

            class Queue

            global containment spare: Queue
            global reference spares: Queue[0..*] = spare
            global reference limit: int = 3

            class Case
        """.trimIndent()
        val globals = parse(model, "globals.semantifyr")

        val contents = contentsOf(globals) {
            listOf(
                it.linkViewOf(globals.featureNamed("spares")),
                it.valueViewOf(globals.featureNamed("limit"), PatternType.Kind.INT),
            )
        }

        assertThat(contents).containsExactly(
            setOf(listOf("spare")),
            setOf(listOf(BigInteger.valueOf(3))),
        )
    }

    @Test
    fun `a redefinition's binding fills the feature it redefines`() {
        val model = """
            package patterns::redefinitions

            class Queue {
                refers capacity: int = 2
            }

            class LargeQueue : Queue {
                redefine refers capacity: int = 6
            }

            class Case {
                contains small: Queue
                contains large: LargeQueue
            }
        """.trimIndent()
        val redefinitions = parse(model, "redefinitions.semantifyr")

        val contents = contentsOf(redefinitions) {
            listOf(
                it.valueViewOf(redefinitions.classNamed("Queue").featureNamed("capacity"), PatternType.Kind.INT),
            )
        }

        assertThat(contents.single()).containsExactlyInAnyOrder(
            listOf("root.small", BigInteger.TWO),
            listOf("root.large", BigInteger.valueOf(6)),
        )
    }

    @Test
    fun `an integer bound to a real feature is filled as a real`() {
        val model = """
            package patterns::promotion

            class Tank {
                refers level: real = 1
            }

            class Case {
                contains tank: Tank
            }
        """.trimIndent()
        val promotion = parse(model, "promotion.semantifyr")

        val contents = contentsOf(promotion) {
            listOf(
                it.valueViewOf(promotion.classNamed("Tank").featureNamed("level"), PatternType.Kind.REAL),
            )
        }

        assertThat(contents.single()).containsExactly(listOf("root.tank", 1.0))
    }

    @Test
    fun `a feature bound to nothing holds no value`() {
        val model = """
            package patterns::absent

            class Queue {
                refers label: string = nothing
            }

            class Case {
                contains queue: Queue
            }
        """.trimIndent()
        val absent = parse(model, "absent.semantifyr")

        val contents = contentsOf(absent) {
            listOf(
                it.valueViewOf(absent.classNamed("Queue").featureNamed("label"), PatternType.Kind.STRING),
            )
        }

        assertThat(contents.single()).isEmpty()
    }

    @Test
    fun `a value of an any-typed feature fills the view of its own kind only`() {
        val model = """
            package patterns::loose

            class Cell {
                refers content: any
            }

            class Case {
                contains number: Cell {
                    redefine refers content: any = 1
                }
                contains text: Cell {
                    redefine refers content: any = "main"
                }
            }
        """.trimIndent()
        val loose = parse(model, "loose.semantifyr")
        val content = loose.classNamed("Cell").featureNamed("content")

        val contents = contentsOf(loose) {
            listOf(
                it.valueViewOf(content, PatternType.Kind.INT),
                it.valueViewOf(content, PatternType.Kind.STRING),
            )
        }

        assertThat(contents).containsExactly(
            setOf(listOf("root.number", BigInteger.ONE)),
            setOf(listOf("root.text", "main")),
        )
    }

    @Test
    fun `a binding that fails to evaluate is an error at its location`() {
        val model = """
            package patterns::failing

            class Queue {
                refers parts: int = 0
                refers share: int = 6 / parts
            }

            class Case {
                contains queue: Queue
            }
        """.trimIndent()
        val failing = parse(model, "failing.semantifyr")
        val share = failing.classNamed("Queue").featureNamed("share")
        validationTestHelper.assertNoErrors(failing)

        assertThatThrownBy {
            contentsOf(failing) {
                listOf(
                    it.valueViewOf(share, PatternType.Kind.INT),
                )
            }
        }.isInstanceOf(IllegalStateException::class.java).hasMessageStartingWith(SourceLocation.prefixFor(share))
    }

    private fun contentsOf(
        modelPackage: OxstsModelPackage,
        viewsOf: (RefinerySymbolProvider) -> List<SymbolView<*>>,
    ): List<Set<List<Any?>>> {
        return prepare(modelPackage.classNamed("Case"), OptimizationConfig.NONE) { prepared ->
            val symbols = prepared.compilationInjector.getInstance(RefinerySymbolProvider::class.java)
            val views = viewsOf(symbols)
            val store = ModelStore.builder().symbols(symbols.symbols).with(QueryInterpreterAdapter.builder()).build()
            val model = RefineryModel(prepared.context.instanceTree, store.createEmptyModel(), emptyMap())
            prepared.compilationInjector.getInstance(RefineryModelInitializer::class.java).initialize(model)
            views.map { view ->
                val cursor = model.model.getInterpretation(view.symbol).all
                val entries = mutableSetOf<List<Any?>>()
                while (cursor.move()) {
                    val key = (0 until cursor.key.size).map {
                        pathOf(model.instanceOf(cursor.key.get(it)))
                    }
                    entries += if (view is KeyOnlyView<*>) {
                        key
                    } else {
                        key + cursor.value
                    }
                }
                entries
            }
        }
    }

}
