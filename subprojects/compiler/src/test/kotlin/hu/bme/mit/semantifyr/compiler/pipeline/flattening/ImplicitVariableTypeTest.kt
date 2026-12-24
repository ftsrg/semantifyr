/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.compiler.pipeline.flattening

import com.google.inject.Inject
import com.google.inject.Injector
import hu.bme.mit.semantifyr.compiler.SemantifyrCompiler
import hu.bme.mit.semantifyr.compiler.pipeline.artifact.ArtifactConfig
import hu.bme.mit.semantifyr.compiler.pipeline.optimization.OptimizationConfig
import hu.bme.mit.semantifyr.compiler.pipeline.utils.normalizedFixtureSource
import hu.bme.mit.semantifyr.compiler.pipeline.utils.serializeFormatted
import hu.bme.mit.semantifyr.oxsts.lang.tests.InjectWithOxsts
import hu.bme.mit.semantifyr.oxsts.lang.tests.utils.OxstsPackageParseHelper
import hu.bme.mit.semantifyr.oxsts.model.oxsts.ClassDeclaration
import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.eclipse.xtext.EcoreUtil2
import org.eclipse.xtext.serializer.ISerializer
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Files
import java.nio.file.Path

// the validator still refuses a variable without a declared type, so these models are compiled unvalidated
@InjectWithOxsts
class ImplicitVariableTypeTest {

    @TempDir
    lateinit var temporaryDirectory: Path

    @Inject
    private lateinit var parseHelper: OxstsPackageParseHelper

    @Inject
    private lateinit var injector: Injector

    @Inject
    private lateinit var serializer: ISerializer

    @Test
    fun `a variable initialized from a data feature takes the feature's datatype`() {
        assertCompilesAsDeclared(
            """
                package flattening::tests
                @VerificationCase
                class Host {
                    refers limit: int = 2
                    var copy%s := limit
                    redefine tran {
                        copy := copy + 1
                    }
                    redefine prop {
                        return EF copy == 3
                    }
                }
            """,
            ": int",
        )
    }

    @Test
    fun `a variable initialized from an instance feature holds an instance of the feature`() {
        assertCompilesAsDeclared(
            """
                package flattening::tests
                class Worker {
                    var done: bool := false
                    tran step() {
                        done := true
                    }
                }
                @VerificationCase
                class Host {
                    contains first: Worker
                    contains second: Worker
                    var current%s := first
                    redefine tran {
                        inline current.step()
                    }
                    redefine prop {
                        return EF first.done
                    }
                }
            """,
            ": first",
        )
    }

    @Test
    fun `a local initialized from an expression takes the expression's type`() {
        assertCompilesAsDeclared(
            """
                package flattening::tests
                @VerificationCase
                class Host {
                    var counter: int := 0
                    redefine tran {
                        var next%s := counter + 1
                        counter := next
                    }
                    redefine prop {
                        return EF counter == 2
                    }
                }
            """,
            ": int",
        )
    }

    @Test
    fun `a local initialized from an instance feature holds an instance of the feature`() {
        assertCompilesAsDeclared(
            """
                package flattening::tests
                class Worker {
                    var done: bool := false
                    tran step() {
                        done := true
                    }
                }
                @VerificationCase
                class Host {
                    contains first: Worker
                    contains second: Worker
                    redefine tran {
                        var current%s := first
                        inline current.step()
                    }
                    redefine prop {
                        return EF first.done
                    }
                }
            """,
            ": first",
        )
    }

    @Test
    fun `a local in a called transition takes the type of the callee's parameter`() {
        assertCompilesAsDeclared(
            """
                package flattening::tests
                class Counter {
                    var count: int := 0
                    tran add(amount: int) {
                        var next%s := amount
                        count := count + next
                    }
                }
                @VerificationCase
                class Host {
                    contains counter: Counter
                    redefine tran {
                        inline counter.add(1)
                    }
                    redefine prop {
                        return EF counter.count == 2
                    }
                }
            """,
            ": int",
        )
    }

    @Test
    fun `a local in a called transition holds an instance of the callee's feature`() {
        assertCompilesAsDeclared(
            """
                package flattening::tests
                class Worker {
                    var done: bool := false
                    tran step() {
                        done := true
                    }
                }
                class Pair {
                    contains first: Worker
                    contains second: Worker
                    tran start() {
                        var current%s := first
                        inline current.step()
                    }
                }
                @VerificationCase
                class Host {
                    contains pair: Pair
                    redefine tran {
                        inline pair.start()
                    }
                    redefine prop {
                        return EF pair.first.done
                    }
                }
            """,
            ": first",
        )
    }

    @Test
    fun `a variable whose initializer has no type is a source error`() {
        assertThatThrownBy {
            compile(
                """
                    package flattening::tests
                    @VerificationCase
                    class Host {
                        var absent := nothing
                    }
                """,
            )
        }
            .isInstanceOf(IllegalStateException::class.java)
            .hasMessageContaining("The type of variable 'absent' cannot be inferred from its initializer")
    }

    private fun assertCompilesAsDeclared(template: String, declaredType: String) {
        assertThat(compile(template.format(""))).isEqualTo(compile(template.format(declaredType)))
    }

    private fun compile(source: String): String {
        val parsed = parseHelper.parse(source.normalizedFixtureSource())
        parsed.assertNoResourceErrors()
        val classDeclaration = EcoreUtil2.eAllOfType(parsed.oxstsPackage, ClassDeclaration::class.java).single {
            it.name == "Host"
        }
        val outputDirectory = Files.createTempDirectory(temporaryDirectory, "case")
        val flattened = SemantifyrCompiler(injector, ArtifactConfig.NONE, OptimizationConfig.NONE).compile(classDeclaration, outputDirectory)
        return serializer.serializeFormatted(flattened.inlinedOxsts)
    }

}
