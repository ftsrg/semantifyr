/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.website

import hu.bme.mit.semantifyr.oxsts.lang.OxstsStandaloneSetup
import hu.bme.mit.semantifyr.portfolios.Portfolios
import hu.bme.mit.semantifyr.verifier.SemantifyrVerifierTestHelper
import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import org.junit.jupiter.api.Named
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.name
import kotlin.io.path.nameWithoutExtension
import kotlin.io.path.walk
import kotlin.time.Duration.Companion.minutes

class ModelVerdictTests {

    companion object {
        private val injector = OxstsStandaloneSetup().createInjectorAndDoEMFRegistration()
        private val helper = injector.getInstance(SemantifyrVerifierTestHelper::class.java)

        @JvmStatic
        fun `Cases Reach Their Expected Verdict`(): List<Arguments> {
            return Path("models").walk().filter {
                it.name == "manifest.json"
            }.map {
                it.parent
            }.sorted().toList().flatMap { directory ->
                CaseManifest.load(directory).models.flatMap { model ->
                    val stage = directory.resolve(model.file)
                    model.cases.map {
                        Arguments.of(Named.of("${directory.name}/${stage.nameWithoutExtension}", stage), it.name)
                    }
                }
            }
        }
    }

    @ParameterizedTest(name = "{0} {1}")
    @MethodSource
    suspend fun `Cases Reach Their Expected Verdict`(stage: Path, caseName: String) {
        val context = helper.semantifyrLoader.loadStandaloneModel(stage)
        val case = helper.collectVerificationCases(context).single {
            it.qualifiedName.substringAfterLast("::") == caseName
        }
        helper.checkTestModel(
            context,
            case,
            verificationPortfolio = Portfolios.SmartFull,
            outputDirectory = SemantifyrVerifierTestHelper.testArtifactRoot(ModelVerdictTests::class.java).resolve(stage.parent.name).resolve(stage.nameWithoutExtension),
            timeout = 2.minutes,
            expectedVerdict = CaseManifest.load(stage.parent).expectedVerdict(stage.name, caseName),
        )
    }
}
