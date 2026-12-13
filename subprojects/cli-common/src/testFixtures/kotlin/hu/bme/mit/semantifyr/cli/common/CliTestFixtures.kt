/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.cli.common

import hu.bme.mit.semantifyr.backend.BackendVerificationResult
import hu.bme.mit.semantifyr.backend.VerificationVerdict
import hu.bme.mit.semantifyr.portfolios.PortfolioProvider
import hu.bme.mit.semantifyr.verifier.FakeBackend
import hu.bme.mit.semantifyr.verifier.FakeConfig
import hu.bme.mit.semantifyr.verifier.fakeMetadata
import hu.bme.mit.semantifyr.verifier.portfolio.SingleBackendPortfolio
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio
import java.nio.file.Path

fun fakePortfolio(id: String, vararg verdicts: VerificationVerdict): SingleBackendPortfolio<FakeConfig> {
    val remaining = ArrayDeque(verdicts.toList())
    val backend = FakeBackend(id) {
        BackendVerificationResult(verdict = remaining.removeFirst(), metadata = fakeMetadata(id))
    }
    return SingleBackendPortfolio(backend, FakeConfig(id))
}

class FakePortfolioProvider(
    portfolio: VerificationPortfolio,
) : PortfolioProvider {
    override val portfolios = listOf(portfolio)
    override val defaultPortfolio = portfolio
}

inline fun <T> withTemporaryRoot(root: Path, block: () -> T): T {
    val previous = System.getProperty("java.io.tmpdir")
    System.setProperty("java.io.tmpdir", root.toString())
    try {
        return block()
    } finally {
        System.setProperty("java.io.tmpdir", previous)
    }
}

inline fun <reified T> jsonLines(output: String): List<T> {
    return output.lines().filter {
        it.isNotBlank()
    }.map {
        jsonLineFormat.decodeFromString<T>(it)
    }
}
