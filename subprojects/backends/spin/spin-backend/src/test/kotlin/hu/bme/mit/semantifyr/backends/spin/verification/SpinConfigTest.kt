/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.spin.verification

import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class SpinConfigTest {

    @Test
    fun `a search depth must be positive`() {
        assertThatThrownBy {
            SpinConfig.SafeDfs.copy(maxSearchDepth = 0)
        }.isInstanceOf(IllegalArgumentException::class.java)
    }
}
