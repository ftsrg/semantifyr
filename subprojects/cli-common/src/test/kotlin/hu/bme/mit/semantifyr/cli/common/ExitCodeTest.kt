/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class ExitCodeTest {

    @Test
    fun `a failure outranks an internal error, an error, a compilation error, a timeout, and an undecided case`() {
        val worst = ExitCode.worst(
            listOf(
                ExitCode.Success,
                ExitCode.Undecided,
                ExitCode.Timeout,
                ExitCode.Compilation,
                ExitCode.Errored,
                ExitCode.Internal,
                ExitCode.Failed,
            ),
        )

        assertThat(worst).isEqualTo(ExitCode.Failed)
    }

    @Test
    fun `an internal error outranks an error, an error outranks a compilation error, a compilation error outranks a timeout, and a timeout outranks an undecided case`() {
        assertThat(ExitCode.worst(listOf(ExitCode.Errored, ExitCode.Internal))).isEqualTo(ExitCode.Internal)
        assertThat(ExitCode.worst(listOf(ExitCode.Compilation, ExitCode.Errored))).isEqualTo(ExitCode.Errored)
        assertThat(ExitCode.worst(listOf(ExitCode.Timeout, ExitCode.Compilation))).isEqualTo(ExitCode.Compilation)
        assertThat(ExitCode.worst(listOf(ExitCode.Undecided, ExitCode.Timeout))).isEqualTo(ExitCode.Timeout)
    }

    @Test
    fun `a code outside the verdict codes has no precedence`() {
        assertThatThrownBy {
            ExitCode.worst(listOf(ExitCode.Success, ExitCode.Usage))
        }.isInstanceOf(IllegalArgumentException::class.java)
    }

    @Test
    fun `a run of passing cases is a success`() {
        assertThat(ExitCode.worst(listOf(ExitCode.Success, ExitCode.Success))).isEqualTo(ExitCode.Success)
    }
}
