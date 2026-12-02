/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.cli

import hu.bme.mit.semantifyr.cli.common.DistributionTestBase
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test
import kotlin.io.path.Path

private val folderModel = Path("src", "endToEndTest", "resources", "DistributionTest").toAbsolutePath()

class DistributionTest : DistributionTestBase("semantifyr-sysml") {

    @Test
    fun `the smoke model is verified and its trace written`() {
        assumeNodeOnPath()

        val run = run(
            "verify", "--json", "--theta-executor", "shell", "--portfolio", "theta-bounded-bmc", "-d", "artifacts", "--case-name", "semantifyr::sysml::model::SwitchOnReachable",
            smokeModel.toAbsolutePath().toString(),
        )

        assertThat(run.exitCode).describedAs(run.stderr).isZero()
        assertThat(reportOf(run).resolveSibling("trace.sysml")).exists()
    }

    @Test
    fun `a model spread over a folder is verified and its trace written`() {
        assumeNodeOnPath()

        val run = run(
            "verify", "--json", "--theta-executor", "shell", "--portfolio", "theta-bounded-bmc", "-d", "artifacts", "--workspace", folderModel.toString(),
            folderModel.resolve("functional-analysis").resolve("CrossStreetVerification.sysml").toString(),
        )

        assertThat(run.exitCode).describedAs(run.stderr).isZero()
        assertThat(reportOf(run).resolveSibling("trace.sysml")).exists()
    }

    @Test
    fun `the distribution carries the SysML v2 semantic library`() {
        assertThat(home.resolve("libraries/sysmlv2")).isDirectoryContaining("glob:**.semantifyr")
    }
}
