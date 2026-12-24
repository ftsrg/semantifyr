/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.backends.nuxmv.executor.NuxmvExecutorKey
import hu.bme.mit.semantifyr.backends.nuxmv.verification.NuxmvConfig
import hu.bme.mit.semantifyr.frontends.sysml.testing.SysMLv2FrontendTestHelper
import hu.bme.mit.semantifyr.portfolios.Backends
import hu.bme.mit.semantifyr.verifier.assumeBackendAvailable
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.nio.file.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.writeText

class ModelFamilyVerdictTest {
    companion object {
        private val helper = SysMLv2FrontendTestHelper()
        private val nuxmv = SingleBackendPortfolio(Backends.Nuxmv.backend, NuxmvConfig.Ic3Invar)

        private const val SIZE = 4

        // each takes one element out of its model: the connection to a part, a region's effect, a level's effect, a second, or a count
        private fun withoutOneElement(family: ModelFamily): String {
            val model = family.model(SIZE)
            return when (family) {
                ModelFamily.Parts -> model.replaceFirst("    flow from part2.next to part3.previous;\n", "")
                ModelFamily.Regions -> model.replaceFirst(" do action { assign even := not even; }", "")
                ModelFamily.Depth -> model.replaceFirst("entry action { assign even := not even; }", "")
                ModelFamily.Time -> model.replaceFirst("after $SIZE [s]", "after ${SIZE - 1} [s]")
                ModelFamily.Data -> model.replaceFirst("count < $SIZE", "count < ${SIZE - 1}").replaceFirst("count >= $SIZE", "count >= ${SIZE - 1}")
            }
        }
    }

    @TempDir
    lateinit var directory: Path

    @BeforeEach
    fun assumeNuxmvAvailable() {
        assumeBackendAvailable(NuxmvExecutorKey)
    }

    private suspend fun verdictsOf(model: String): Map<String, String> {
        val source = directory.resolve("model").createDirectories().resolve("model.sysml")
        source.writeText(model)
        val frontend = helper.buildFrontend(source, nuxmv, directory.resolve("output"))
        return frontend.verificationCases().associate {
            it.qualifiedName.substringAfterLast("::") to frontend.verify(it).outcome.report.result.verdict.name
        }
    }

    @ParameterizedTest
    @EnumSource
    suspend fun `one case passes and one fails`(family: ModelFamily) {
        val expected = ModelFamily.cases.associate {
            it.name to it.verdict.name
        }

        assertThat(verdictsOf(family.model(SIZE))).isEqualTo(expected)
    }

    @ParameterizedTest
    @EnumSource
    suspend fun `both verdicts change when one element is taken out`(family: ModelFamily) {
        val model = withoutOneElement(family)

        assertThat(model).isNotEqualTo(family.model(SIZE))
        assertThat(verdictsOf(model)).isEqualTo(mapOf("Passing" to "Failed", "Failing" to "Passed"))
    }

    @Test
    suspend fun `a region can be done while another waits`() {
        val someDone = """
verification def SomeDone {
    subject system : Regions;

    objective {
        verify requirement {
            require constraint {
                eventually(isStateActive(system.Behaviour.region1.Done) and isStateActive(system.Behaviour.region$SIZE.Waiting))
            }
        }
    }
}
"""

        assertThat(verdictsOf(ModelFamily.Regions.model(SIZE) + someDone)).containsEntry("SomeDone", "Passed")
    }
}
