/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.frontends.sysml.benchmark

import hu.bme.mit.semantifyr.frontends.sysml.wrapper.SysMLv2Compiler
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.io.TempDir
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.EnumSource
import java.nio.file.Path
import kotlin.io.path.writeText

class ModelFamilyTest {

    @TempDir
    lateinit var directory: Path

    @ParameterizedTest
    @EnumSource
    fun `the frontend accepts every family`(family: ModelFamily) {
        val source = directory.resolve("model.sysml")
        source.writeText(family.model(3))

        val compiled = SysMLv2Compiler(directory.resolve("cache")).compile(source, directory.resolve("model.semantifyr"))

        assertThat(compiled).isNotEmptyFile()
    }
}
