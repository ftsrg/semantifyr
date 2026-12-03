/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.backends.uppaal.verification

import hu.bme.mit.semantifyr.backend.SoundnessDirection
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class UppaalConfigTest {

    @Test
    fun `a configuration running verifyta's over-approximation over-approximates`() {
        assertThat(UppaalConfig("over", "-t 1 -A").soundness).isEqualTo(SoundnessDirection.OverApproximating)
    }
}
