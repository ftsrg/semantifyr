/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli

import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class SemantifyrCommandTest {

    @Test
    suspend fun `help exits with success`() {
        val result = runCli("verify", "--help")

        assertThat(result.statusCode).isZero()
        assertThat(result.stdout).contains("Usage: semantifyr verify")
    }

    @Test
    suspend fun `no command is a usage error`() {
        val result = runCli()

        assertThat(result.statusCode).isEqualTo(2)
        assertThat(result.stderr).contains("Usage: semantifyr")
    }
}
