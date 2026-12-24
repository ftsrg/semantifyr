/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.corpuscheck

import hu.bme.mit.semantifyr.cli.common.CaseFailureLine
import hu.bme.mit.semantifyr.cli.common.CasePhase
import hu.bme.mit.semantifyr.cli.common.ExitCode
import hu.bme.mit.semantifyr.cli.common.VerifyOutcomeLine
import hu.bme.mit.semantifyr.cli.common.jsonLineFormat
import hu.bme.mit.semantifyr.verifier.discovery.CaseManifest
import hu.bme.mit.semantifyr.verifier.discovery.ManifestCase
import hu.bme.mit.semantifyr.verifier.discovery.ManifestModel
import hu.bme.mit.semantifyr.verifier.discovery.ManifestVerdict
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.writeText
import kotlin.time.Duration.Companion.seconds

class CorpusCheckerTest {

    @TempDir
    lateinit var corpus: Path

    private val runs = mutableListOf<Path>()

    private fun writeManifest(vararg models: ManifestModel) {
        corpus.resolve("manifest.json").writeText(jsonLineFormat.encodeToString(CaseManifest(models.toList())))
    }

    private fun answering(vararg lines: String, exitCode: Int = 0): Launcher {
        return Launcher { folder, file ->
            runs.add(folder.resolve(file))
            LauncherRun(exitCode, lines.joinToString("\n"))
        }
    }

    private fun outcome(case: String, exitCode: ExitCode): String {
        return jsonLineFormat.encodeToString(VerifyOutcomeLine(case, exitCode.code, "report.json", 1.seconds, 2.seconds))
    }

    private fun statuses(checks: List<CaseCheck>): Map<String, CaseStatus> {
        return checks.associate {
            it.case to it.status
        }
    }

    @Test
    fun `a case passes only when the launcher answers its expected verdict`() {
        writeManifest(
            ManifestModel(
                "Model.gamma",
                cases = listOf(
                    ManifestCase("Holds", ManifestVerdict.Passed),
                    ManifestCase("Violated", ManifestVerdict.Failed),
                    ManifestCase("Slow", ManifestVerdict.Passed),
                    ManifestCase("Wrong", ManifestVerdict.Passed),
                ),
            ),
        )
        val checker = CorpusChecker(
            answering(
                outcome("Model.Holds", ExitCode.Success),
                outcome("Model.Violated", ExitCode.Failed),
                outcome("Model.Slow", ExitCode.Timeout),
                outcome("Model.Wrong", ExitCode.Failed),
            ),
        )

        val checks = checker.check(corpus)

        assertThat(statuses(checks)).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "Holds" to CaseStatus.Reached,
                "Violated" to CaseStatus.Reached,
                "Slow" to CaseStatus.Missed,
                "Wrong" to CaseStatus.Missed,
            ),
        )
        assertThat(checks).filteredOn {
            !it.passing
        }.hasSize(2)
    }

    @Test
    fun `a case without an answer and a case the manifest does not list fail`() {
        writeManifest(
            ManifestModel(
                "model.sysml",
                cases = listOf(
                    ManifestCase("Compiles", ManifestVerdict.Passed),
                    ManifestCase("Silent", ManifestVerdict.Passed),
                ),
            ),
        )
        val failure = jsonLineFormat.encodeToString(CaseFailureLine("semantifyr::sysml::model::Compiles", ExitCode.Compilation.code, CasePhase.Compilation, "no such state"))
        val checker = CorpusChecker(
            answering(
                failure,
                outcome("semantifyr::sysml::model::Unlisted", ExitCode.Success),
                exitCode = ExitCode.Compilation.code,
            ),
        )

        val checks = checker.check(corpus)

        assertThat(statuses(checks)).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "Compiles" to CaseStatus.Missed,
                "Silent" to CaseStatus.Unanswered,
                "semantifyr::sysml::model::Unlisted" to CaseStatus.Unlisted,
            ),
        )
        assertThat(checks).noneMatch {
            it.passing
        }
    }

    @Test
    fun `a case without a verdict fails naming the case and the other cases run`() {
        writeManifest(
            ManifestModel(
                "model.sysml",
                cases = listOf(
                    ManifestCase("Known", ManifestVerdict.Passed),
                    ManifestCase("Unjudged", ManifestVerdict.Unknown),
                ),
            ),
        )
        val checker = CorpusChecker(answering(outcome("semantifyr::sysml::model::Known", ExitCode.Success)))

        val checks = checker.check(corpus)

        assertThat(runs).containsExactly(corpus.resolve("model.sysml"))
        assertThat(statuses(checks)).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "Known" to CaseStatus.Reached,
                "Unjudged" to CaseStatus.NoVerdict,
            ),
        )
        assertThat(
            checks.single {
                it.status == CaseStatus.NoVerdict
            }.passing,
        ).isFalse
    }

    @Test
    fun `an output line that is neither an outcome nor a failure fails naming the line`() {
        writeManifest(
            ManifestModel(
                "Model.gamma",
                cases = listOf(
                    ManifestCase("Holds", ManifestVerdict.Passed),
                ),
            ),
        )
        val checker = CorpusChecker(answering(outcome("Model.Holds", ExitCode.Success), "Compiling Model.Holds"))

        val checks = checker.check(corpus)

        assertThat(statuses(checks)).containsExactlyInAnyOrderEntriesOf(
            mapOf(
                "Holds" to CaseStatus.Reached,
                "Compiling Model.Holds" to CaseStatus.Unreadable,
            ),
        )
        val unreadable = checks.single {
            it.status == CaseStatus.Unreadable
        }
        assertThat(unreadable.passing).isFalse
        assertThat(unreadable.toString()).contains("Compiling Model.Holds")
    }
}
