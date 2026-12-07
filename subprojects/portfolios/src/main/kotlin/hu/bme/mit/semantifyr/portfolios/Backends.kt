/*
 * SPDX-FileCopyrightText: 2026 The Semantifyr Authors
 *
 * SPDX-License-Identifier: EPL-2.0
 */

package hu.bme.mit.semantifyr.portfolios

import hu.bme.mit.semantifyr.backend.BackendConfig
import hu.bme.mit.semantifyr.backend.VerificationBackend
import hu.bme.mit.semantifyr.backends.nuxmv.executor.NUXMV_BINARY
import hu.bme.mit.semantifyr.backends.nuxmv.verification.NuxmvBackend
import hu.bme.mit.semantifyr.backends.spin.executor.SPIN_BINARY
import hu.bme.mit.semantifyr.backends.spin.verification.SpinBackend
import hu.bme.mit.semantifyr.backends.theta.ThetaBackend
import hu.bme.mit.semantifyr.backends.theta.executor.THETA_BINARY
import hu.bme.mit.semantifyr.backends.uppaal.executor.UPPAAL_BINARY
import hu.bme.mit.semantifyr.backends.uppaal.verification.UppaalBackend
import hu.bme.mit.semantifyr.verifier.portfolio.VerificationPortfolio

class RegisteredBackend<C : BackendConfig>(
    val backend: VerificationBackend<C>,
    val displayName: String,
    val binary: String,
) {
    val id = backend.id
}

object Backends {
    val Theta = RegisteredBackend(ThetaBackend(), "Theta", THETA_BINARY)
    val Nuxmv = RegisteredBackend(NuxmvBackend(), "nuXmv", NUXMV_BINARY)
    val Spin = RegisteredBackend(SpinBackend(), "Spin", SPIN_BINARY)
    val Uppaal = RegisteredBackend(UppaalBackend(), "Uppaal", UPPAAL_BINARY)

    val all = listOf(
        Theta,
        Nuxmv,
        Spin,
        Uppaal,
    )

    fun of(portfolio: VerificationPortfolio): List<RegisteredBackend<*>> {
        val backendIds = portfolio.legs.map {
            it.backend.id
        }.toSet()
        return all.filter {
            it.id in backendIds
        }
    }

    fun byId(id: String): RegisteredBackend<*> {
        return all.single {
            it.id == id
        }
    }
}
