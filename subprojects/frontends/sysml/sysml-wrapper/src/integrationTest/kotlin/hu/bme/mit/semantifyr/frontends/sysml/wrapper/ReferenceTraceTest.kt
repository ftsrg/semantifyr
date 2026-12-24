/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.wrapper

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.nio.file.Path
import kotlin.io.path.Path
import kotlin.io.path.createDirectories
import kotlin.io.path.readText

class ReferenceTraceTest {

    @TempDir
    lateinit var temporaryDirectory: Path

    // the fork's golden test compares the text whole, the command writes it only when SysIDE validates it
    @Test
    fun `the bundled trace command generates a valid trace of the reference report`() {
        val generated = generateTrace(REPORT, temporaryDirectory.resolve("out").resolve("trace.sysml"))

        assertThat(generated.readText()).contains("package ${CASE}Trace {")
    }

    @Test
    fun `a failed trace generation writes no trace`() {
        val output = temporaryDirectory.resolve("out").resolve("trace.sysml")
        val compiler = SysMLv2Compiler(temporaryDirectory.resolve("cache"))
        val nameMap = nameMapPath(compiler.compile(MODEL, MODEL.parent, temporaryDirectory.resolve("compiled").resolve("crossroads.semantifyr")))
        output.parent.createDirectories()

        assertThatThrownBy {
            compiler.trace(MODEL, MODEL.parent, nameMap, nameMap, output)
        }.isInstanceOf(IllegalStateException::class.java)
        assertThat(output.parent).isEmptyDirectory()
    }

    private fun generateTrace(report: Path, output: Path): Path {
        val compiler = SysMLv2Compiler(temporaryDirectory.resolve("cache"))
        val compiled = compiler.compile(MODEL, MODEL.parent, temporaryDirectory.resolve("compiled").resolve("crossroads.semantifyr"))
        output.parent.createDirectories()
        return compiler.trace(MODEL, MODEL.parent, report, nameMapPath(compiled), output)
    }

    companion object {
        private val MODEL = Path("..", "models", "tests", "crossroads.sysml")
        private val REPORT = Path("src", "integrationTest", "resources", "ReferenceTraceTest", "crossroads-green.report.json")
        private const val CASE = "TrafficLightABehaviorNormalGreenUnreachableViolated"
    }
}
