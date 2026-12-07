/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.live.backend.server

import hu.bme.mit.semantifyr.portfolios.Backends
import org.assertj.core.api.Assertions.assertThat
import org.junit.jupiter.api.Test

class BackendProcessMetricsTest {

    @Test
    fun `a JVM whose command line names Theta's launcher is Theta`() {
        val commandLine = "/usr/lib/jvm/bin/java -jar /opt/theta/${Backends.Theta.binary}.jar --model model.xsts"

        assertThat(backendOf(commandLine, "/usr/lib/jvm/bin/java", listOf("-jar"))).isEqualTo(Backends.Theta.id)
    }

    @Test
    fun `a process is the backend its command names`() {
        assertThat(backendOf(Backends.Spin.binary, Backends.Spin.binary, emptyList())).isEqualTo(Backends.Spin.id)
    }

    @Test
    fun `a process is the backend whose binary its command path ends in`() {
        val command = "/opt/nuxmv/bin/${Backends.Nuxmv.binary}"

        assertThat(backendOf(command, command, listOf("-int"))).isEqualTo(Backends.Nuxmv.id)
    }

    @Test
    fun `a process of no backend is other`() {
        assertThat(backendOf("/usr/bin/gcc -o pan pan.c", "/usr/bin/gcc", listOf("-o"))).isEqualTo("other")
    }
}
