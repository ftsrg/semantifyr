/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.corpuscheck

import com.github.ajalt.clikt.testing.CliktCommandTestResult
import com.github.ajalt.clikt.testing.test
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
import kotlin.io.path.createDirectories
import kotlin.io.path.createFile
import kotlin.io.path.writeText
import kotlin.time.Duration.Companion.seconds

class CorpusCheckCommandTest {

    @TempDir
    lateinit var directory: Path

    private var passedOptions = emptyList<String>()

    @Test
    fun `what follows two dashes goes to the launcher`() {
        val result = check(ExitCode.Success, "--", "--coverage", "static")

        assertThat(result.statusCode).describedAs(result.output).isZero()
        assertThat(passedOptions).containsExactly("--coverage", "static")
    }

    @Test
    fun `two corpora of one name are refused, since their artifacts would mix`() {
        val other = directory.resolve("other/corpus").createDirectories()

        val result = check(ExitCode.Success, "--corpus", other.toString())

        assertThat(result.statusCode).isNotZero()
        assertThat(result.stderr).contains("corpus, corpus")
    }

    @Test
    fun `a run with a failed case exits with 1`() {
        val result = check(ExitCode.Failed)

        assertThat(result.statusCode).describedAs(result.output).isEqualTo(1)
        assertThat(result.stdout).contains("1 of 1 cases failed")
    }

    @Test
    fun `a run whose cases all pass exits with 0`() {
        val result = check(ExitCode.Success)

        assertThat(result.statusCode).describedAs(result.output).isZero()
        assertThat(result.stdout).contains("0 of 1 cases failed")
    }

    private fun check(answer: ExitCode, vararg trailing: String): CliktCommandTestResult {
        val corpus = directory.resolve("corpus").createDirectories()
        val manifest = CaseManifest(
            listOf(
                ManifestModel(
                    "Model.gamma",
                    cases = listOf(
                        ManifestCase("Holds", ManifestVerdict.Passed),
                    ),
                ),
            ),
        )
        corpus.resolve("manifest.json").writeText(jsonLineFormat.encodeToString(manifest))
        val outcome = VerifyOutcomeLine("Model.Holds", answer.code, "report.json", 1.seconds, 2.seconds)
        val command = CorpusCheckCommand { _, _, _, _, options ->
            passedOptions = options
            Launcher { _, _ ->
                LauncherRun(answer.code, jsonLineFormat.encodeToString(outcome))
            }
        }
        return command.test(
            listOf(
                "--launcher",
                directory.resolve("launcher").createFile().toString(),
                "--corpus",
                corpus.toString(),
                "-d",
                directory.resolve("artifacts").toString(),
            ) + trailing,
        )
    }
}
